package Plugins::MaterialSkin::Away::ApiPhone;

# THIS PHONE AS ONE OF LYRION'S PLAYERS (Mallard's ApiPhone.pm, its relay half). Its player: Phones.pm, Relay.pm.
#   POST /musicd/api/phone/hello  {device_id, name, max_rate, streams} → {player_id, name, mode, away, streams}: its player,
#        started ([streams] true: the phone plays a track by its id as it is made, and the plugin sends one so: PhoneStream.pm)
#   POST /musicd/api/phone/bye    {player_id}       → its player stopped (paused first if Lyrion has it playing)
#   GET  /musicd/api/phone/events?player_id=        → the player's commands for the phone (Server-Sent Events)
#   POST /musicd/api/phone/report {player_id, ev, seq, ms, playing, form, volume, muted} → what the phone plays (and its own level)
# [&q=opus[&kbps=128|96]]: the Opus form (256 kbps unless kbps says 128 or 96; Opus::kbpsOf).
#   GET  /musicd/api/phone/track?player_id=&seq=[&q=opus] → one track as Lyrion sent it (bit-perfect), or its Opus (made
#        by the opus helper, never on Lyrion's thread); sent once it is all here (a minute at most), Range by Lyrion's own sender
#   GET  /musicd/api/phone/players                  → the phones' players
# and its tracks kept ahead (PhoneFiles.pm):
#   GET  /musicd/api/phone/ahead?player_id=&count=[&q=opus][&have=id,id] → { tracks: [{ id, title, artist, album }], playing }: the
#        next [count] library tracks after the playing one (named too, when a file), in Lyrion's play order; from then on the
#        plugin keeps that many ready, but for those the phone already holds ([have]: a file from home plays on away)
#   GET  /musicd/api/phone/file?id=[&q=opus]        → the track itself (bit-perfect) or its Opus; an Opus not made yet and
#        read from its start is sent AS IT IS MADE (PhoneStream.pm); a Range waits for the whole file (3 minutes at most),
#        sent by Lyrion's own sender
#   POST /musicd/api/phone/at {player_id, track_id, ms, playing} → Lyrion goes where the phone got to while it played on
#        from its cache by itself

use strict;
use Plugins::MaterialSkin::Away::Opus;
use Plugins::MaterialSkin::Away::PhoneFiles;
use Plugins::MaterialSkin::Away::PhoneStream;
use Plugins::MaterialSkin::Away::Phones;

sub routes { ('phone/events' => \&_events, 'phone/track' => \&_track, 'phone/ahead' => \&_ahead, 'phone/file' => \&_file,
	'phone/players' => sub { $_[1]->(200, { players => Plugins::MaterialSkin::Away::Phones::list() }) }) }
sub posts { ('phone/hello' => \&_hello, 'phone/bye' => \&_bye, 'phone/report' => \&_report, 'phone/at' => \&_at) }

my $ID = qr/^[0-9a-f]{2}(?::[0-9a-f]{2}){5}$/i;

sub _q { my $v = shift; ref $v eq 'ARRAY' ? $v->[0] : $v }
# The form a request asks for: 0 the file itself, else the Opus bitrate.
sub _opus { my $q = shift; Plugins::MaterialSkin::Away::Opus::kbpsOf(_q($q->{q}), _q($q->{kbps})) }

sub _hello {
	my ($q, $done) = @_;
	my $dev = $q->{device_id} // ''; $dev =~ s/^\s+|\s+$//g;
	return $done->(400, { error => 'device_id required' }) unless Plugins::MaterialSkin::Away::Phones::okDevice($dev);
	my $via = $Plugins::MaterialSkin::Away::Api::VIA;   # over the tailnet (Listener.pm): away from home
	my $out = Plugins::MaterialSkin::Away::Phones::hello({ deviceId => $dev, name => $q->{name}, maxRate => $q->{max_rate}, ip => $via,
		streams => $q->{streams} ? 1 : 0 });
	Plugins::MaterialSkin::Away::PhoneFiles::forget($out->{player_id});   # its form asked anew (PhoneFiles.pm)
	$done->(200, { %$out, away => $via ? \1 : \0, streams => \1 });   # it sends a track by its id as it is made (PhoneStream.pm)
}

sub _bye { my ($q, $done) = @_; $done->(200, { ok => Plugins::MaterialSkin::Away::Phones::bye('' . ($q->{player_id} // '')) ? \1 : \0 }) }

sub _events {
	my ($q, $done) = @_;
	my $id = _q($q->{player_id}) // '';
	return $done->(400, { error => 'player_id required' }) unless $id =~ $ID;
	return $done->(404, { error => "That phone isn't playing untouched" }) unless Plugins::MaterialSkin::Away::Phones::relayOf($id);
	$done->(200, { __raw => sub { Plugins::MaterialSkin::Away::Phones::events($id, @_) } });
}

sub _report {
	my ($q, $done) = @_;
	my ($id, $ev) = ('' . ($q->{player_id} // ''), '' . ($q->{ev} // ''));
	return $done->(400, { error => 'player_id and ev required' }) unless $id =~ $ID && $ev =~ /^(?:started|pos|drained|failed|note)$/;
	if ($ev eq 'note') {   # what the phone saw (its player's errors, the fallback): into Lyrion's log, where the owner reads it
		(my $t = '' . ($q->{text} // '')) =~ s/[\r\n]+/ /g;
		Slim::Utils::Log::logger('plugin.musicd-away')->info("phone $id says: " . substr($t, 0, 400));
		return $done->(200, { ok => \1 });
	}
	my $seq = defined $q->{seq} && !ref $q->{seq} && "$q->{seq}" =~ /^-?\d+$/ ? 0 + $q->{seq} : undef;
	my $ms = defined $q->{ms} && !ref $q->{ms} && "$q->{ms}" =~ /^-?\d+(?:\.\d+)?$/ ? 0 + $q->{ms} : 0;
	my $ok = Plugins::MaterialSkin::Away::Phones::report($id, { ev => $ev, seq => $seq, ms => $ms, playing => $q->{playing} ? 1 : 0, form => $q->{form},
		(exists $q->{volume} ? (volume => $q->{volume}, muted => $q->{muted}) : ()) });   # its own volume (item 260)
	$done->(200, { ok => $ok ? \1 : \0 });
}

sub _track {
	my ($q, $done) = @_;
	my $id = _q($q->{player_id}) // '';
	my $seq = _q($q->{seq}) // '';
	my $opus = _opus($q);
	my $relay = $id =~ $ID ? Plugins::MaterialSkin::Away::Phones::relayOf($id) : undef;
	return $done->(404, { error => 'No such track' }) unless $relay && $seq =~ /^\d+$/ && $relay->item($seq, $opus);
	$relay->whole($seq, $opus, 60, sub {
		my $it = $relay->item($seq, $opus);
		return $done->(503, { error => "The track isn't all here" }) unless shift && $it;
		$done->(200, { __file => $it->{file}, type => $it->{mime} }, { 'X-Content-Type-Options' => 'nosniff' });
	});
}

sub _player { my $id = shift // ''; $id =~ $ID ? Slim::Player::Client::getClient($id) : undef }

sub _ahead {
	my ($q, $done) = @_;
	my $client = _player(_q($q->{player_id})) or return $done->(404, { error => 'No such player' });
	my $count = _q($q->{count}) // 0;
	my @have = grep { /^\d{1,12}$/ } split /,/, (_q($q->{have}) // '');
	Plugins::MaterialSkin::Away::PhoneFiles::ahead($client, ("$count" =~ /^\s*(\d+)/ ? $1 : 0), _opus($q), sub { my ($tracks, $playing) = @_; $done->(200, { tracks => $tracks, playing => $playing }) }, \@have);
}

sub _file {
	my ($q, $done) = @_;
	my ($id, $opus) = (_q($q->{id}) // '', _opus($q));
	return $done->(200, { __raw => sub { Plugins::MaterialSkin::Away::PhoneStream::send($id, $opus, @_) } }) if streams($id, $opus, _range());
	Plugins::MaterialSkin::Away::PhoneFiles::serve($id, $opus, sub {
		my ($code, $path, $type, $why) = @_;
		$path ? $done->($code, { __file => $path, type => $type }, { 'X-Content-Type-Options' => 'nosniff' }) : $done->($code, { error => $why });
	});
}

# Whether /phone/file sends track [id] in form [opus] as it is made: its Opus, not made yet, read from its start ([range]
# none: a seek needs the whole file's length).
sub streams { my ($id, $opus, $range) = @_; return $opus && $id =~ /^\d+$/ && !(defined $range && length $range) && !Plugins::MaterialSkin::Away::PhoneFiles::ready($id, $opus) ? 1 : 0 }
sub _range { my $r = $Plugins::MaterialSkin::Away::Api::REQUEST; $r ? scalar $r->header('Range') : undef }

sub _at {
	my ($q, $done) = @_;
	my $client = _player('' . ($q->{player_id} // '')) or return $done->(404, { error => 'No such player' });
	my $tid = '' . ($q->{track_id} // '');
	return $done->(400, { error => 'track_id required' }) unless $tid =~ /^\d+$/;
	my $ms = defined $q->{ms} && !ref $q->{ms} && "$q->{ms}" =~ /^\d+(?:\.\d+)?$/ ? 0 + $q->{ms} : 0;
	Plugins::MaterialSkin::Away::PhoneFiles::at($client, $tid, $ms, $q->{playing} && $q->{playing} ne 'false' ? 1 : 0, $done);
}

1;
