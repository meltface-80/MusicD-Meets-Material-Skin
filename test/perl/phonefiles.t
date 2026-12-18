#!/usr/bin/perl
# The phone's tracks kept ahead (PhoneFiles.pm), against stand-ins for Lyrion: the next tracks in Lyrion's order, made
# one at a time and only by the newest ask; one making per file whatever asks for it; the relay told which track each
# is only for a phone that keeps tracks ahead, and played by its id only once ready; a fetch that waits, fails or times
# out answers once; Lyrion sent where the phone got to; the kept Opus held to their size, a file being made untouched.
use strict;
use warnings;
no warnings qw(redefine once);
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;
use File::Temp qw(tempdir);
use Slim::Utils::Timers;

my $D = tempdir(CLEANUP => 1);
my (@asked, @makes, %status, %tracks, $streaming);
package Slim::Control::Request;
our @SUBS; sub subscribe { push @SUBS, $_[0] }
sub executeRequest { my ($c, $cmd) = @_; push @asked, join(' ', @$cmd); bless { r => $cmd->[0] eq 'status' ? $status{ $c->id } : {} }, 'Answer' }
package Answer; sub getResults { $_[0]{r} }
package Ev; sub client { $_[0]{c} }
package Slim::Schema; sub find { my (undef, undef, $id) = @_; $tracks{$id} }
package Slim::Utils::Misc; sub pathFromFileURL { (my $p = shift) =~ s{^file://}{}; $p }
package Track; sub remote { 0 } sub url { $_[0]{url} } sub content_type { $_[0]{type} } sub id { $_[0]{id} }
package Song; sub currentTrack { $_[0]{track} } sub seekdata { $_[0]{seek} }
package Client; sub id { $_[0]{id} } sub streamingSong { $streaming }
package Slim::Player::Client; sub getClient { bless { id => $_[0] }, 'Client' }
package main;
require Plugins::MaterialSkin::Away::PhoneFiles;
my $P = 'Plugins::MaterialSkin::Away::PhoneFiles';
$Plugins::MaterialSkin::Away::PhoneFiles::DIR = "$D/opus";
*Plugins::MaterialSkin::Away::Opus::make = sub { push @makes, [@_] };
Plugins::MaterialSkin::Away::PhoneFiles::init(undef);

# Library tracks 1..6, each a file; the queue plays 1 then 2..6.
for my $n (1 .. 6) { my $f = "$D/$n.flac"; open(my $fh, '>', $f); print $fh 'fLaC'; close $fh; $tracks{$n} = bless { id => $n, url => "file://$f", type => 'flc' }, 'Track' }
my $PL = '02:4d:00:00:00:01';
my $client = bless { id => $PL }, 'Client';
my $row = sub { my ($i, $id, %o) = @_; +{ 'playlist index' => $i, id => $id, url => "file://$D/$id.flac", title => "T$id", artist => 'A', album => 'B', %o } };
$status{$PL} = { mode => 'play', time => 30, playlist_loop => [ map { $row->($_ - 1, $_) } 1 .. 6 ] };
# The making [n] ends [ok], having written its Opus when it did (as the helper renames it into place).
my $made = sub { my ($n, $ok) = @_; my $m = $makes[$n]; if ($ok) { open(my $fh, '>', $m->[2]); print $fh 'OggS' . ('x' x 100); close $fh } $m->[3]->($ok, $ok ? undef : 'step 1 ended 1') };

subtest 'pure' => sub {
	is(Plugins::MaterialSkin::Away::PhoneFiles::own({ id => 7, url => 'file:///m/a.flac' }), '7', 'a library file');
	is(Plugins::MaterialSkin::Away::PhoneFiles::own({ id => 7, remote => 1 }), undef, 'a remote track: none');
	is(Plugins::MaterialSkin::Away::PhoneFiles::own({ id => -3, url => 'qobuz://1.flac' }), undef, 'a streaming one: none');
	my $rows = [ $row->(0, 1), $row->(1, 2), { id => 9, url => 'tidal://9' }, $row->(3, 3), $row->(4, 2) ];
	is_deeply(Plugins::MaterialSkin::Away::PhoneFiles::idsAhead($rows), ['2', '3'], 'after the playing one, files only, each once');
	is(Plugins::MaterialSkin::Away::PhoneFiles::namesAhead($rows)->{3}{title}, 'T3', 'named');
	is(Plugins::MaterialSkin::Away::PhoneFiles::queueIndexOf($rows, '3'), 3, 'where a track is in the queue');
	is(Plugins::MaterialSkin::Away::PhoneFiles::queueIndexOf($rows, '8'), undef, 'not in it');
	is(Plugins::MaterialSkin::Away::PhoneFiles::mimeOf('flc'), 'audio/flac', 'a type as its MIME');
	is(Plugins::MaterialSkin::Away::PhoneFiles::playingOf([ { id => 9, url => 'tidal://9' } ]), undef, 'a streaming one playing: not named');
};

subtest 'ahead: in order, one at a time, only the newest ask' => sub {
	my ($got, $playing);
	Plugins::MaterialSkin::Away::PhoneFiles::ahead($client, 3, 128, sub { ($got, $playing) = @_ });
	is_deeply($playing, { id => '1', title => 'T1', artist => 'A', album => 'B' }, 'the playing one named');
	is_deeply([ map { $_->{id} } @$got ], [2, 3, 4], 'the next three after the playing one');
	is($got->[0]{title}, 'T2', 'with their names');
	is(scalar @makes, 1, 'one making at a time');
	like($makes[0][2], qr{/2-128\.ogg$}, 'the first, at the asked bitrate');
	$made->(0, 1);
	is(scalar @makes, 2, 'made: the next begins');
	like($makes[1][2], qr{/3-128\.ogg$}, 'in order');
	# A newer ask while track 3 is being made: the old run stops when its making ends.
	$status{$PL}{playlist_loop} = [ map { $row->($_ - 4, $_) } 4 .. 6 ];
	Plugins::MaterialSkin::Away::PhoneFiles::ahead($client, 2, 128, sub { $got = shift });
	is_deeply([ map { $_->{id} } @$got ], [5, 6], 'the newer ask');
	is(scalar @makes, 3, 'its own run began');
	like($makes[2][2], qr{/5-128\.ogg$}, 'with its first');
	$made->(1, 1);
	is(scalar @makes, 3, 'the old run ended with its making: nothing more of it');
	$made->(2, 0);
	is(scalar @makes, 4, 'a failed making: the run goes on');
	like($makes[3][2], qr{/6-128\.ogg$}, 'to the next');
	$made->(3, 1);
	is(scalar @makes, 4, 'all done');
};

subtest 'one making per file' => sub {
	@makes = ();
	my @answers;
	Plugins::MaterialSkin::Away::PhoneFiles::serve('1', 96, sub { push @answers, [@_] }) for 1 .. 2;
	is(scalar @makes, 1, 'two asks, one making');
	$made->(0, 1);
	is(scalar @answers, 2, 'both answered');
	is($answers[0][0], 200, 'ready');
	like($answers[1][1], qr{/1-96\.ogg$}, 'the same file');
	Plugins::MaterialSkin::Away::PhoneFiles::serve('1', 96, sub { push @answers, [@_] });
	is(scalar @makes, 1, 'kept: not made again');
	Plugins::MaterialSkin::Away::PhoneFiles::serve('2', 0, sub { push @answers, [@_] });
	is_deeply([ @{ $answers[-1] }[0, 2] ], [200, 'audio/flac'], 'the file itself, as it is');
	Plugins::MaterialSkin::Away::PhoneFiles::serve('99', 0, sub { push @answers, [@_] });
	is($answers[-1][0], 502, 'a track Lyrion hasn\'t: 502');
	Plugins::MaterialSkin::Away::PhoneFiles::serve('x/../1', 0, sub { push @answers, [@_] });
	is($answers[-1][0], 400, 'not an id: 400');
};

subtest 'a fetch that waits too long answers once' => sub {
	@makes = ();
	my @answers;
	local *Time::HiRes::time = sub { 1000 };
	Plugins::MaterialSkin::Away::PhoneFiles::serve('3', 256, sub { push @answers, [@_] });
	{ no warnings; local *Time::HiRes::time = sub { 1000 + 181 }; Slim::Utils::Timers::run(0) }
	is_deeply([ map { $_->[0] } @answers ], [503], 'still being made after three minutes: 503');
	$made->(0, 1);
	is(scalar @answers, 1, 'its making ending later answers nothing more');
};

subtest 'the moves of Lyrion keep it ahead, once per burst' => sub {
	Slim::Utils::Timers::clear();
	@makes = ();
	$status{$PL}{playlist_loop} = [ map { $row->($_ - 1, $_) } 1 .. 3 ];
	Plugins::MaterialSkin::Away::PhoneFiles::ahead($client, 2, 0, sub {});   # the files themselves: nothing to make
	my $ev = bless { c => $client }, 'Ev';
	$Slim::Control::Request::SUBS[0]->($ev) for 1 .. 3;
	is(Slim::Utils::Timers::pending(), 1, 'three events, one timer');
	@asked = ();
	{ no warnings; local *Time::HiRes::time = sub { 1e10 }; Slim::Utils::Timers::run(0) }
	is_deeply(\@asked, ['status - 3 tags:ual'], 'Lyrion asked once');
};

subtest 'identify' => sub {
	my @said;
	my $cb = sub { @said = @_ };
	$streaming = bless { track => $tracks{2}, seek => undef }, 'Song';
	Plugins::MaterialSkin::Away::PhoneFiles::ahead($client, 0, 0, sub {});
	Plugins::MaterialSkin::Away::PhoneFiles::identify($client, 1, $cb);
	is_deeply(\@said, ['2', 0, 0, 'orig'], 'a phone keeping none ahead: by its id all the same, never "ready" (no form said)');
	Plugins::MaterialSkin::Away::PhoneFiles::ahead($client, 2, 0, sub {});
	Plugins::MaterialSkin::Away::PhoneFiles::identify($client, 1, $cb);
	is_deeply(\@said, ['2', 0, 1, 'orig'], 'the file itself: ready, by its id');
	Plugins::MaterialSkin::Away::PhoneFiles::ahead($client, 2, 128, sub {});
	$streaming = bless { track => $tracks{4}, seek => undef }, 'Song';
	Plugins::MaterialSkin::Away::PhoneFiles::identify($client, 1, $cb);
	is_deeply(\@said, ['4', 0, 0, 'opus128'], 'its Opus not made yet: not ready');
	is_deeply([ map { [ $_->[2] =~ m{/(\d+-128\.ogg)$} ] } grep { $_->[2] =~ m{/4-128\.ogg$} } @makes ], [ ['4-128.ogg'] ], '…and its making begun now (the phone fetches it as it is made)');
	Plugins::MaterialSkin::Away::PhoneFiles::identify($client, 1, $cb);
	is(scalar(grep { $_->[2] =~ m{/4-128\.ogg$} } @makes), 1, '…once, whoever asks again');
	$streaming = bless { track => $tracks{2}, seek => { timeOffset => 61.5 } }, 'Song';
	Plugins::MaterialSkin::Away::PhoneFiles::identify($client, 1, $cb);
	is_deeply(\@said, ['2', 61500, 1, 'opus128'], 'a seek: where it starts');
	$streaming = bless { track => $tracks{2}, seek => { sourceStreamOffset => 9999 } }, 'Song';
	Plugins::MaterialSkin::Away::PhoneFiles::identify($client, 1, $cb);
	is_deeply(\@said, [undef], 'a start named only in bytes: the player\'s bytes');
};

subtest 'a hello forgets the form asked before' => sub {
	my @said;
	$streaming = bless { track => $tracks{2}, seek => undef }, 'Song';
	# Asked on Lyrion's subnet: the file. The phone says hello again, now away (owner, 14 Dec: 24/96 FLAC over mobile data).
	Plugins::MaterialSkin::Away::PhoneFiles::ahead($client, 2, 0, sub {});
	Plugins::MaterialSkin::Away::PhoneFiles::forget($PL);
	Plugins::MaterialSkin::Away::PhoneFiles::identify($client, 1, sub { @said = @_ });
	is_deeply([ @said[0, 2, 3] ], ['2', 0, 'orig'], 'by its id, never "ready" in the form forgotten: the phone fetches it in its own');
	Plugins::MaterialSkin::Away::PhoneFiles::ahead($client, 2, 96, sub {});
	Plugins::MaterialSkin::Away::PhoneFiles::identify($client, 1, sub { @said = @_ });
	is($said[3], 'opus96', 'asked again: its new form');
	Plugins::MaterialSkin::Away::PhoneFiles::forget(undef);
	Plugins::MaterialSkin::Away::PhoneFiles::identify($client, 1, sub { @said = @_ });
	is($said[3], 'opus96', 'no player named: nothing forgotten');
};

subtest 'at: Lyrion goes where the phone got to' => sub {
	Slim::Utils::Timers::clear();
	$status{$PL} = { mode => 'play', time => 3, playlist_loop => [ map { $row->($_ + 1, $_) } 2 .. 6 ] };   # 2 at index 3
	my @out;
	@asked = ();
	Plugins::MaterialSkin::Away::PhoneFiles::at($client, '4', 42_000, 1, sub { @out = @_ });
	is($out[0], 200, 'answered');
	is($out[1]{index}, 5, 'the track\'s place');
	is_deeply([ @asked[1 .. $#asked] ], ['playlist index 5', 'time 42.0', 'play'], 'there, at its place, playing');
	@asked = ();
	$status{$PL} = { mode => 'play', time => 41, playlist_loop => [ $row->(5, 4) ] };
	Plugins::MaterialSkin::Away::PhoneFiles::at($client, '4', 42_000, 1, sub { @out = @_ });
	is_deeply([ @asked[1 .. $#asked] ], [], 'in step already: nothing moved');
	@asked = ();
	Plugins::MaterialSkin::Away::PhoneFiles::at($client, '4', 42_000, 0, sub { @out = @_ });
	Plugins::MaterialSkin::Away::PhoneFiles::at($client, '4', 42_000, 0, sub { @out = @_ });
	is(Slim::Utils::Timers::pending(), 1, 'paused on the phone: one pause, two seconds on');
	{ no warnings; local *Time::HiRes::time = sub { 1e10 }; Slim::Utils::Timers::run(0) }
	is($asked[-1], 'pause 1', 'paused');
	Plugins::MaterialSkin::Away::PhoneFiles::at($client, '8', 0, 1, sub { @out = @_ });
	is($out[0], 409, 'a track not in the queue: 409');
};

subtest 'the kept Opus held to their size' => sub {
	my $dir = $Plugins::MaterialSkin::Away::PhoneFiles::DIR;
	opendir(my $dh, $dir); unlink map { "$dir/$_" } grep { !/^\./ } readdir $dh; closedir $dh;
	for my $n (1 .. 4) { open(my $fh, '>', "$dir/$n.ogg"); print $fh 'x' x 1000; close $fh; utime(1000 + $n, 1000 + $n, "$dir/$n.ogg") }
	open(my $fh, '>', "$dir/9.ogg.part"); print $fh 'x' x 5000; close $fh;
	local $Plugins::MaterialSkin::Away::PhoneFiles::MAX_BYTES = 2500;
	Plugins::MaterialSkin::Away::PhoneFiles::_prune();
	ok(!-e "$dir/1.ogg" && !-e "$dir/2.ogg", 'the least recently used went');
	ok(-e "$dir/3.ogg" && -e "$dir/4.ogg", 'the newest stayed');
	ok(-e "$dir/9.ogg.part", 'a file being made is never touched');
};

subtest 'what the phone holds already is not made' => sub {
	@makes = ();
	my $dir = $Plugins::MaterialSkin::Away::PhoneFiles::DIR;   # no Opus kept from the subtests before
	opendir(my $dh, $dir); unlink map { "$dir/$_" } grep { !/^\./ } readdir $dh; closedir $dh;
	$status{$PL}{playlist_loop} = [ map { $row->($_ - 1, $_) } 1 .. 6 ];
	# Away, the phone holds tracks 2 and 4 as files from home (owner, 14 Dec): only 3 and 5 are made, in order.
	my $got;
	Plugins::MaterialSkin::Away::PhoneFiles::ahead($client, 4, 256, sub { $got = shift }, ['2', '4', 'x']);
	is_deeply([ map { $_->{id} } @$got ], [2, 3, 4, 5], 'all four told, in order (its plan for playing on)');
	is(scalar @makes, 1, 'one making');
	like($makes[0][2], qr{/3\.ogg$}, 'the first it lacks');
	$made->(0, 1);
	is(scalar @makes, 2, 'then the next');
	like($makes[1][2], qr{/5\.ogg$}, 'it lacks 5 too');
	$made->(1, 1);
	is(scalar @makes, 2, 'nothing more');
	# Lyrion moves on: the same holds, until the phone asks again.
	Plugins::MaterialSkin::Away::PhoneFiles::ahead($client, 4, 256, sub {}, []);
	like($makes[2][2], qr{/2\.ogg$}, 'asked again holding none: made');
};

done_testing();
