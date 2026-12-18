#!/usr/bin/perl
# The phone's player inside Lyrion (Relay.pm, Slimproto.pm), played against a stand-in Lyrion over socket pairs: HELO
# with the phone's MAC and capabilities, a track's bytes fetched and offered to the phone, THE ORDERING TRAP (DSCO and
# STMd held until the phone says it started), pause and resume, and the queue dropped.
use strict;
use warnings;
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;
use File::Temp qw(tempdir);
use Slim::Utils::Timers;
use Slim::Networking::Select;
use Slim::Networking::Async;
use Plugins::MaterialSkin::Away::Slimproto;
use Plugins::MaterialSkin::Away::Relay;

my $SP = 'Plugins::MaterialSkin::Away::Slimproto';
my $tmp = tempdir(CLEANUP => 1);
my @toPhone;
my $streams = 1;   # the phone plays a track by its id as it is made (it said so at hello)
my $relay = Plugins::MaterialSkin::Away::Relay->new({ mac => '02:4d:01:02:03:04', name => 'Test phone', maxRate => 96000,
	dir => "$tmp/relay", send => sub { push @toPhone, shift }, streams => sub { $streams } })->start;

my ($lyrion) = map { $_->[1] } @Slim::Networking::Async::OPENED;
ok($lyrion, 'connected to Lyrion\'s Slimproto port');

# Every whole frame the player has sent Lyrion so far: [op, payload] (player→server: op, u32 length, payload).
sub fromPlayer {
	my @f;
	$lyrion->blocking(0);
	my $buf = '';
	while (defined(my $n = sysread($lyrion, my $b, 65536))) { last unless $n; $buf .= $b }
	$lyrion->blocking(1);
	while (length($buf) >= 8) { my ($op, $len) = unpack('a4 N', $buf); push @f, [$op, substr($buf, 8, $len)]; substr($buf, 0, 8 + $len) = '' }
	return @f;
}
sub events { map { $_->[0] eq 'STAT' ? substr($_->[1], 0, 4) : $_->[0] } grep { $_->[0] ne 'STAT' || substr($_->[1], 0, 4) ne 'STMt' } @_ }
# A server→player frame: u16 length (op + payload), op, payload; read by the relay as Lyrion's loop would.
sub toPlayer { my ($op, $p) = @_; syswrite($lyrion, pack('n', 4 + length $p) . $op . $p); Slim::Networking::Select::readable($relay->{sock}) }
sub strm {
	my %o = (command => 's', autostart => '1', format => 'f', pcmSize => '?', threshold => 1, replayGain => 0, port => 9000, request => "GET /stream.mp3?player=x HTTP/1.0\r\n\r\n", @_);
	return pack('aaaaaaaCCCaCCCNnN', $o{command}, $o{autostart}, $o{format}, $o{pcmSize}, '?', '?', '?', $o{threshold}, 0, 0, '0', 0, 0, 0, $o{replayGain}, $o{port}, 0) . $o{request};
}

my @f = fromPlayer();
is($f[0][0], 'HELO', 'it says HELO first');
is(join(':', map { sprintf '%02x', $_ } unpack('C6', substr($f[0][1], 2, 6))), '02:4d:01:02:03:04', '…with the phone\'s MAC');
like($f[0][1], qr/ModelName=MusicD Material,.*MaxSampleRate=96000/, '…as MusicD Material, at the phone\'s highest rate');
like($f[0][1], qr/wav,alc,ogg,ops,flc,mp3/, '…its formats in passthrough order');

subtest 'a track that starts playback, and the ordering trap' => sub {
	@toPhone = ();
	toPlayer('strm', strm(replayGain => 32768));
	my ($track) = map { $_->[1] } grep { $_->[0]{PeerPort} == 9000 } @Slim::Networking::Async::OPENED;
	ok($track, 'the track\'s stream asked of Lyrion\'s web port');
	sysread($track, my $req, 4096);
	like($req, qr{^GET /stream\.mp3\?player=x HTTP/1\.0\r\n\r\n$}, '…in one write, as Lyrion\'s request said');
	is_deeply([events(fromPlayer())], ['STMf', 'STMc'], 'STMf, then STMc once connected');
	is($toPhone[0]{cmd}, 'add', 'the phone offered the track');
	is($toPhone[0]{gain_db}, -6.02, '…with Lyrion\'s ReplayGain in dB');
	ok(${ $toPhone[0]{fresh} } && ${ $toPhone[0]{play} }, '…as a fresh start that plays');
	syswrite($track, "HTTP/1.0 200 OK\r\nContent-Type: audio/flac\r\n\r\nfLaC" . ('x' x 1000));
	Slim::Networking::Select::readable((grep { $_->[0] != $relay->{sock} } values %Slim::Networking::Select::READ)[0][0]);
	close $track;
	Slim::Networking::Select::readable($_->[0]) for grep { $_->[0] != $relay->{sock} } values %Slim::Networking::Select::READ;
	my @ev = events(fromPlayer());
	is_deeply(\@ev, ['RESP'], 'the whole track read: only RESP, DSCO and STMd held (the trap)');
	my $item = $relay->item(1, 0);
	ok($item->{done} && $item->{size} == 1004, 'the track kept whole for the phone');
	$relay->phoneEvent({ ev => 'started', seq => 1, ms => 0, form => 'orig' });
	is_deeply([events(fromPlayer())], ['STMs', 'DSCO', 'STMd'], 'the phone started it: STMs, then DSCO and STMd');
};

subtest 'pause, resume' => sub {
	toPlayer('strm', strm(command => 'p', request => ''));
	is_deeply([events(fromPlayer())], ['STMp'], 'paused: STMp');
	is($toPhone[-1]{cmd}, 'pause', '…the phone told');
	ok(!$relay->playing, '…not playing');
	toPlayer('strm', strm(command => 'u', request => ''));
	is_deeply([events(fromPlayer())], ['STMr'], 'resumed: STMr');
	is($toPhone[-1]{cmd}, 'resume', '…the phone told');
	ok($relay->holdsCurrent, 'it holds the track the phone plays');
};

subtest 'the queue let go' => sub {
	toPlayer('strm', strm(command => 'q', request => ''));
	is_deeply([events(fromPlayer())], ['STMf'], 'strm q: STMf');
	is($toPhone[-1]{cmd}, 'stop', '…the phone told to stop');
	is($relay->item(1, 0), undef, '…its tracks forgotten');
};

subtest 'Lyrion asks for the name' => sub {
	toPlayer('setd', "\0");
	my ($setd) = grep { $_->[0] eq 'SETD' } fromPlayer();
	is($setd->[1], "\0Test phone\0", 'SETD with the phone\'s name');
};

# A phone that keeps tracks ahead (PhoneFiles.pm identify): a track the plugin holds whole goes by its id and Lyrion's
# stream is let go; one not ready yet is the player's bytes, as before.
subtest 'by its id from its start, part-way once ready, else the bytes' => sub {
	my ($ready, $at) = (1, 0);
	$relay->{identify} = sub { $_[1]->('42', $at, $ready, 'opus128') };
	@toPhone = ();
	my %was = map { ("$_->[1]" => 1) } @Slim::Networking::Async::OPENED;
	toPlayer('strm', strm());
	my ($track) = map { $_->[1] } grep { $_->[0]{PeerPort} == 9000 && !$was{"$_->[1]"} } @Slim::Networking::Async::OPENED;
	my ($add) = grep { $_->{cmd} eq 'add' } @toPhone;
	is_deeply([ @$add{qw(track_id form start_ms)}, ${ $add->{ready} } ], ['42', 'opus128', 0, 1], 'the add names the track, its form, ready');
	fromPlayer();
	syswrite($track, "HTTP/1.0 200 OK\r\nContent-Type: audio/flac\r\n\r\nfLaC");
	Slim::Networking::Select::readable($_->[0]) for grep { $_->[0] != $relay->{sock} } values %Slim::Networking::Select::READ;
	my $seq = $add->{seq};
	ok($relay->item($seq, 0)->{failed}, 'Lyrion\'s stream let go: nothing of it for /phone/track');
	is_deeply([events(fromPlayer())], ['RESP'], 'DSCO and STMd held until the phone starts it (the trap)');
	$relay->phoneEvent({ ev => 'started', seq => $seq, ms => 0, form => 'opus128' });
	is_deeply([events(fromPlayer())], ['STMs', 'DSCO', 'STMd'], 'started from its id: STMs, DSCO, STMd');
	close $track;

	# Not made yet, from its start: by its id all the same (the plugin sends it as it is made, PhoneStream.pm).
	$ready = 0;
	my $start = sub {
		@toPhone = ();
		%was = map { ("$_->[1]" => 1) } @Slim::Networking::Async::OPENED;
		toPlayer('strm', strm(autostart => '0'));
		($track) = map { $_->[1] } grep { $_->[0]{PeerPort} == 9000 && !$was{"$_->[1]"} } @Slim::Networking::Async::OPENED;
		($add) = grep { $_->{cmd} eq 'add' } @toPhone;
		syswrite($track, "HTTP/1.0 200 OK\r\nContent-Type: audio/flac\r\n\r\nfLaC" . ('y' x 100));
		Slim::Networking::Select::readable($_->[0]) for grep { $_->[0] != $relay->{sock} } values %Slim::Networking::Select::READ;
	};
	$start->();
	is_deeply([ $add->{track_id}, ${ $add->{ready} } ], ['42', 0], 'not ready: named, not ready');
	ok($relay->item($add->{seq}, 0)->{failed}, '…from its start: by its id all the same, Lyrion\'s stream let go');
	close $track;
	# An older app (it didn't say it streams at hello): the player's bytes, as before.
	$streams = 0;
	$start->();
	ok(!$relay->item($add->{seq}, 0)->{failed} && $relay->item($add->{seq}, 0)->{size} == 104, 'an older app, not ready: the player\'s bytes read for it');
	close $track;
	$streams = 1;
	# Part-way into a track not made whole: nothing to seek in, so the player's bytes.
	$at = 61_500;
	$start->();
	is($add->{start_ms}, 61_500, 'part-way, not ready: where it starts said');
	ok(!$relay->item($add->{seq}, 0)->{failed} && $relay->item($add->{seq}, 0)->{size} == 104, '…the player\'s bytes read for the phone');
	close $track;
	delete $relay->{identify};
};

$relay->stop;
ok(!-d "$tmp/relay", 'stopped: its folder gone');
done_testing;
