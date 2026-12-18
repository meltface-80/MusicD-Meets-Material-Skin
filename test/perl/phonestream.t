#!/usr/bin/perl
# A track sent as it is made (PhoneStream.pm), against stand-ins for Lyrion's sender: nothing said until a head of it is
# there; then the growing Opus sent a piece at a time, never more than QUEUE waiting; read on from the same place once
# renamed whole, the answer ended when all of it is sent; a making that fails before any byte is a 502, part-way the
# answer cut short (never ended as if whole); /phone/file sends this way only an Opus not made yet, read from its start.
use strict;
use warnings;
no warnings qw(redefine once);
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;
our $now; BEGIN { $now = 1000; *CORE::GLOBAL::time = sub { int $now } }
use File::Temp qw(tempdir);
use HTTP::Response;
use Slim::Utils::Timers;
use Time::HiRes ();
{ no warnings "prototype"; *Time::HiRes::time = sub { $now } }
# Lyrion's loop for [secs]: the clock moved on a tenth at a time, each timer due by then fired.
sub step { my $secs = shift; for (1 .. $secs * 10) { $now += 0.1; Slim::Utils::Timers::run(0) } }

my $D = tempdir(CLEANUP => 1);
my (@out, $closed, $made, $grow, $readyNow);
*Slim::Web::HTTP::addHTTPResponse = sub { my ($c, $r, $body, $head, $chunked) = @_; push @out, { head => $head, chunked => $chunked, body => $$body, code => $r->code, type => scalar $r->content_type } };
*Slim::Web::HTTP::closeHTTPSocket = sub { $closed++ };
*Plugins::MaterialSkin::Away::Api::reply = sub { my ($c, $r, $body) = @_; push @out, { code => $r->code, body => $$body, reply => 1 } };
package Conn; sub connected { 1 }
package main;
require Plugins::MaterialSkin::Away::PhoneStream;
require Plugins::MaterialSkin::Away::ApiPhone;
my $S = 'Plugins::MaterialSkin::Away::PhoneStream';
my $OUT = "$D/7-128.ogg";
*Plugins::MaterialSkin::Away::PhoneFiles::opusFile = sub { $OUT };
*Plugins::MaterialSkin::Away::PhoneFiles::prepare = sub { $made = $_[2] };
*Plugins::MaterialSkin::Away::PhoneFiles::growing = sub { $grow ? { %$grow } : undef };
*Plugins::MaterialSkin::Away::PhoneFiles::ready = sub { $readyNow };
my $write = sub { open(my $fh, '>>', "$OUT.part") or die; binmode $fh; print $fh $_[0]; close $fh };
my $body = sub { join '', map { $_->{body} } grep { !$_->{head} && !$_->{reply} } @out };
my $start = sub { @out = (); ($closed, $made) = (0, undef); unlink $OUT, "$OUT.part"; Slim::Utils::Timers::clear(); $S->can('send')->('7', 128, bless({}, 'Conn'), HTTP::Response->new(200)) };

subtest 'pick (pure)' => sub {
	is_deeply([ $S->can('pick')->(undef, undef) ], [], 'nothing made, nothing growing: none yet');
	is_deeply([ $S->can('pick')->(undef, { path => 'a.part' }) ], ['a.part', 0], 'growing: its growing file');
	is_deeply([ $S->can('pick')->(['a.ogg', 'audio/ogg'], { path => 'a.part' }) ], ['a.ogg', 1], 'made: the whole file');
	is_deeply([ $S->can('pick')->(['', ''], { path => 'a.part' }) ], [], 'the making failed: none');
};

subtest 'sent as it is made' => sub {
	$grow = { path => "$OUT.part", gen => 1 };
	$start->();
	ok($made, 'its making asked for');
	$write->('x' x 1000);
	step(1);
	is(scalar @out, 0, 'under a head of it there: nothing said yet');
	$write->('y' x (40 * 1024));
	step(1);
	is_deeply([ @{ $out[0] }{qw(head code type)} ], [1, 200, 'audio/ogg'], 'a head of it there: 200, an Ogg');
	is(length $body->(), 41 * 1024 - 24, 'what there is of it sent');
	$write->('z' x 10);
	step(1);
	is(length $body->(), 41 * 1024 - 14, 'more sent as it grows');
	# Made whole: renamed under it, read on from the same place, the answer ended.
	$write->('w' x (300 * 1024));
	rename "$OUT.part", $OUT;
	step(1);
	is(length $body->(), 41 * 1024 - 14 + 300 * 1024, 'renamed whole before its making says so: read on from the same place');
	$made->($OUT, 'audio/ogg');
	undef $grow;
	step(5);
	is(length $body->(), 41 * 1024 - 14 + 300 * 1024, 'all of it sent, once');
	is_deeply([ @{ $out[-1] }{qw(head chunked body)} ], [0, 0, ''], '…the answer ended');
	ok(!$closed, '…not cut');
	is(Slim::Utils::Timers::pending(), 0, '…nothing left running');
};

subtest 'never more than QUEUE waiting in Lyrion\'s output' => sub {
	$grow = { path => "$OUT.part", gen => 2 };
	my $conn = bless {}, 'Conn';
	@out = (); ($closed, $made) = (0, undef); unlink $OUT, "$OUT.part"; Slim::Utils::Timers::clear();
	$write->('a' x (64 * 1024));
	$Slim::Web::HTTP::outbuf{$conn} = [ { length => 600 * 1024, offset => 0 } ];
	$S->can('send')->('7', 128, $conn, HTTP::Response->new(200));
	step(1);
	is($out[0]{code}, 200, 'answered');
	is(length $body->(), 0, 'but none read while QUEUE waits to go');
	$Slim::Web::HTTP::outbuf{$conn} = [];
	step(1);
	is(length $body->(), 64 * 1024, 'sent once it has gone');
	delete $Slim::Web::HTTP::outbuf{$conn};
	Slim::Utils::Timers::clear();
};

subtest 'a making that fails' => sub {
	$grow = { path => "$OUT.part", gen => 3 };
	$start->();
	$made->();
	step(1);
	is_deeply([ @{ $out[0] }{qw(reply code)} ], [1, 502], 'before any of it: a 502, never a 200 with no audio');
	is(scalar @out, 1, '…once');
	$grow = { path => "$OUT.part", gen => 4 };
	$start->();
	$write->('b' x (40 * 1024));
	step(1);
	is($out[0]{code}, 200, 'part-way: begun');
	$made->();
	undef $grow;
	step(1);
	is($closed, 1, '…then cut short, never ended as if whole');
	ok(!grep({ !$_->{head} && !$_->{chunked} } @out), '…no end sent');
	$grow = { path => "$OUT.part", gen => 5 };
	$start->();
	$write->('c' x (40 * 1024));
	step(1);
	$grow = { path => "$OUT.part", gen => 6 };   # its making let go and begun again
	step(1);
	is($closed, 1, 'a growing file let go under it: cut short, never sent on from another');
	$grow = undef;
	$start->();
	step(179);
	is(scalar @out, 0, 'nothing of it yet: waits');
	step(3);
	is_deeply([ @{ $out[0] }{qw(reply code)} ], [1, 503], 'nothing in WAIT: a 503, the phone asks again');
	is(Slim::Utils::Timers::pending(), 0, '…nothing left running');
};

subtest '/phone/file: which are sent as they are made' => sub {
	my $streams = Plugins::MaterialSkin::Away::ApiPhone->can('streams');
	$readyNow = 0;
	is($streams->('7', 128, undef), 1, 'an Opus not made yet, from its start: as it is made');
	is($streams->('7', 0, undef), 0, 'the track itself: Lyrion\'s sender');
	is($streams->('7', 128, 'bytes=1000-'), 0, 'a seek: waits for the whole (its length known)');
	is($streams->('x', 128, undef), 0, 'no id');
	$readyNow = 1;
	is($streams->('7', 128, undef), 0, 'made already: Lyrion\'s sender (Range and all)');
};

# Where the phone says it streams (hello), and the relay asks (Phones.pm).
my $src = sub { local $/; open(my $fh, '<', "$FindBin::Bin/../../MaterialSkin/Away/$_[0]") or die $!; <$fh> };
like($src->('ApiPhone.pm'), qr/Phones::hello\(\{.*?streams => \$q->\{streams\} \? 1 : 0 \}\)/s, 'hello passes on whether the phone streams');
like($src->('ApiPhone.pm'), qr/\$done->\(200, \{ %\$out, away => [^;]*, streams => \\1 \}\);/, '…and answers that the plugin sends a track as it is made');
like($src->('Phones.pm'), qr/sub hello \{.*?\$p->\{streams\} = \$h->\{streams\} \? 1 : 0;.*?\n\}/s, '…kept for its player, each hello');
like($src->('Phones.pm'), qr/Relay->new\(\{.*?streams => sub \{ \$p->\{streams\} \}/s, '…which its relay asks, each track');

done_testing;
