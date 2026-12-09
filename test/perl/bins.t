#!/usr/bin/perl
# The programs the plugin carries (MaterialSkin/Bin/<arch>/opusenc, mallarddsp: Mallard's opusenc workflow's builds) are
# the very files its manifest names, every one of them, and runnable where they are not .exe.
use strict;
use warnings;
use FindBin;
use Test::More;
use Digest::SHA ();

my $bin = "$FindBin::Bin/../../MaterialSkin/Bin";
open(my $fh, '<', "$bin/opusenc.sha256") or die "manifest: $!";
my %want = map { /^([0-9a-f]{64})\s+\*?(\S+)$/ ? ($2 => $1) : () } <$fh>;
close $fh;
ok(keys %want >= 14, 'the manifest names both programs for every platform');
for my $f (sort keys %want) {
	is(-f "$bin/$f" ? Digest::SHA->new(256)->addfile("$bin/$f")->hexdigest : 'missing', $want{$f}, "$f: as built");
	ok(-x "$bin/$f", "$f: runnable") unless $f =~ /\.exe$/;
}
opendir(my $dh, $bin) or die;
my @extra = grep { my $a = $_; -d "$bin/$a" && !/^\./ && grep({ my $p = "$a/$_"; !$want{$p} } do { opendir(my $d, "$bin/$a"); grep { !/^\./ } readdir $d }) } readdir $dh;
is_deeply(\@extra, [], 'nothing there the manifest does not name');
ok(-f "$bin/soxr-LICENCE", "soxr's licence beside them (mallarddsp links it)");
done_testing;
