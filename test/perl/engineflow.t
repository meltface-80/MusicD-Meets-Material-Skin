#!/usr/bin/perl
# The engine made ready OFF Lyrion's thread (Engine.pm ensure, Helpers/engine.pl, EngineFile.pm): Lyrion's thread only
# downloads; the real helper checks and unpacks. One ensure however often asked, every caller answered once; a download
# that is short or corrupt never becomes the engine; an engine already on disk is checked, not fetched again; a damaged
# one on disk is fetched afresh.
use strict;
use warnings;
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;
use File::Temp qw(tempdir);
use Digest::SHA ();
use Time::HiRes ();
use Slim::Utils::Timers;
use Slim::Networking::Async::HTTP;
use Plugins::MaterialSkin::Away::Engine;

my $tmp = tempdir(CLEANUP => 1);
$Plugins::MaterialSkin::Away::Helper::DIR = "$tmp/jobs";
$Plugins::MaterialSkin::Away::Engine::DIR = "$tmp/engine";
{ no warnings 'once'; *Slim::Utils::OSDetect::details = sub { { binArch => 'x86_64-linux-gnu-thread-multi' } } }
my $arch = Plugins::MaterialSkin::Away::Engine::arch();

# A small "engine" and its gzip, named by a pin of the test's own.
my $engine = "#!/bin/sh\necho engine\n" . ('x' x 50000);
open(my $fh, '>', "$tmp/e") or die; binmode $fh; print {$fh} $engine; close $fh;
system("gzip -9n -c '$tmp/e' > '$tmp/e.gz'") == 0 or die 'gzip';
my $gz = do { local $/; open(my $g, '<', "$tmp/e.gz") or die; binmode $g; <$g> };
my %s = (b256 => Digest::SHA::sha256_hex($engine), g256 => Digest::SHA::sha256_hex($gz), b1 => Digest::SHA::sha1_hex($engine), g1 => Digest::SHA::sha1_hex($gz));
open($fh, '>', "$tmp/pin.txt") or die;
print {$fh} "build 1234567\n$s{b256} $s{g256} " . length($gz) . " $arch $s{b1} $s{g1}\n";
close $fh;
$Plugins::MaterialSkin::Away::Engine::PIN = "$tmp/pin.txt";
my $bin = "$tmp/engine/bin/musicdnet-1234567-$arch";

sub loopUntil {
	my ($cond, $secs) = @_;
	my $end = Time::HiRes::time() + ($secs || 15);
	while (!$cond->() && Time::HiRes::time() < $end) { select(undef, undef, undef, 0.05); Slim::Utils::Timers::run(0) }
	return $cond->();
}
sub ensure { my $got = shift; Plugins::MaterialSkin::Away::Engine::ensure(sub { push @$got, [@_] }) }

subtest 'a download cut short never becomes the engine' => sub {
	my @got;
	ensure(\@got);
	is(scalar @Slim::Networking::Async::HTTP::SENT, 1, 'one download asked for');
	Slim::Networking::Async::HTTP::finish(0, 200, substr($gz, 0, 100));
	ok(loopUntil(sub { @got }), 'answered');
	ok(!defined $got[0][0] && $got[0][1] =~ /wrong size/, 'refused: the wrong size');
	ok(!-e $bin && !-e "$bin.part" && !-e "$bin.gz.part", 'nothing left behind');
};

subtest 'a corrupt download of the right size' => sub {
	@Slim::Networking::Async::HTTP::SENT = ();
	my @got;
	ensure(\@got);
	(my $bad = $gz) =~ s/^(.{40})./$1\x00/s;
	Slim::Networking::Async::HTTP::finish(0, 200, $bad);
	ok(loopUntil(sub { @got }), 'answered');
	like($got[0][1], qr/checksum/, "refused: it doesn't match");
	ok(!-e $bin, 'no engine');
};

subtest 'an HTTP error' => sub {
	@Slim::Networking::Async::HTTP::SENT = ();
	my @got;
	ensure(\@got);
	Slim::Networking::Async::HTTP::finish(0, 404, 'Not Found');
	is_deeply([map { $_->[0] } @got], [undef], 'answered at once');
	like($got[0][1], qr/HTTP 404/, 'with its code');
};

subtest 'three callers at once: one download, one answer each, the engine checked and in place' => sub {
	@Slim::Networking::Async::HTTP::SENT = ();
	my @got;
	ensure(\@got) for 1 .. 3;
	is(scalar @Slim::Networking::Async::HTTP::SENT, 1, 'one download for all three');
	like($Slim::Networking::Async::HTTP::SENT[0]{args}{request}->uri, qr{/musicdnet-1234567-\Q$arch\E\.gz$}, "this machine's build");
	is($Slim::Networking::Async::HTTP::SENT[0]{args}{request}->protocol, 'HTTP/1.1', 'asked as HTTP/1.1');
	Slim::Networking::Async::HTTP::finish(0, 200, $gz);
	is(scalar @got, 0, 'nobody answered while the helper works (the thread is free)');
	ok(loopUntil(sub { @got == 3 }), 'all three answered');
	is_deeply([map { $_->[0] } @got], [($bin) x 3], 'with the engine');
	ok(-x $bin, 'runnable');
	is(do { local $/; open(my $f, '<', $bin) or die; <$f> }, $engine, 'the very bytes');
	ok(!-e "$bin.gz.part" && !-e "$bin.part", 'the download and the part gone');
};

subtest 'already on disk: checked, not fetched' => sub {
	@Slim::Networking::Async::HTTP::SENT = ();
	my @got;
	ensure(\@got);
	ok(loopUntil(sub { @got }), 'answered');
	is($got[0][0], $bin, 'the engine');
	is(scalar @Slim::Networking::Async::HTTP::SENT, 0, 'nothing downloaded');
};

subtest 'damaged on disk: fetched afresh' => sub {
	@Slim::Networking::Async::HTTP::SENT = ();
	open(my $f, '>>', $bin) or die; print {$f} 'tampered'; close $f;
	my @got;
	ensure(\@got);
	ok(loopUntil(sub { @Slim::Networking::Async::HTTP::SENT }), 'the check failed: downloaded again');
	Slim::Networking::Async::HTTP::finish(0, 200, $gz);
	ok(loopUntil(sub { @got }), 'answered');
	is($got[0][0], $bin, 'the engine, whole again');
	is(do { local $/; open(my $g, '<', $bin) or die; <$g> }, $engine, 'its own bytes');
};

done_testing;
