#!/usr/bin/perl
# Ported from Mallard (meltface-80/MusicD-LMS-Remote lms-plugin/test) by tools/port/mallard-test.py.
# The Tailscale engine the plugin downloads on switch-on (lms-plugin/MallardHelper/Engine.pm, bug-list item 70, Step 79):
# the pinned build read from engine.txt, this machine's platform as the workflow names its builds, the download's address,
# and the unpacking and checking (gzip by hand over Compress::Raw::Zlib; sha256, else sha1).
use strict;
use warnings;
use FindBin;
use File::Temp qw(tempdir);

use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More ();
sub ok { my ($label, $cond) = @_; Test::More::ok($cond, $label) }
require Plugins::MaterialSkin::Away::Engine;
require Plugins::MaterialSkin::Away::EngineFile;
my $E = 'Plugins::MaterialSkin::Away::Engine';

my $h64 = sub { $_[0] x 64 };
my $h40 = sub { $_[0] x 40 };
my $text = join("\n", "# a comment", "build 78a5dd2",
	join(' ', $h64->('a'), $h64->('b'), 9000000, 'x86_64-linux', $h40->('c'), $h40->('d')),
	join(' ', $h64->('1'), $h64->('2'), 9100000, 'MSWin32-x64-multi-thread.exe', $h40->('3'), $h40->('4')), '');
my $p = Plugins::MaterialSkin::Away::Engine::parse($text);
ok("the build and each platform's file read", $p && $p->{build} eq '78a5dd2' && keys %{ $p->{files} } == 2);
ok("…its checksums, size, and whether it is an .exe", $p->{files}{'x86_64-linux'}{gz256} eq $h64->('b') && $p->{files}{'x86_64-linux'}{size} == 9000000
	&& !$p->{files}{'x86_64-linux'}{exe} && $p->{files}{'MSWin32-x64-multi-thread'}{exe} && $p->{files}{'MSWin32-x64-multi-thread'}{bin1} eq $h40->('3'));
ok("a line that isn't a manifest line: nothing is trusted", !defined Plugins::MaterialSkin::Away::Engine::parse("build 78a5dd2\nnot a line\n"));
ok("a short checksum: nothing is trusted", !defined Plugins::MaterialSkin::Away::Engine::parse("build 78a5dd2\n" . join(' ', 'abc', $h64->('b'), 1, 'x86_64-linux', $h40->('c'), $h40->('d'))));
ok("no build named: nothing", !defined Plugins::MaterialSkin::Away::Engine::parse(join(' ', $h64->('a'), $h64->('b'), 1, 'x86_64-linux', $h40->('c'), $h40->('d'))));
ok("an empty file: nothing", !defined Plugins::MaterialSkin::Away::Engine::parse(''));

my @A = (
	['x86_64-linux-gnu-thread-multi', 'linux', 'x86_64', 'x86_64-linux'], ['i386-linux', 'linux', 'x86_64', 'x86_64-linux'],
	['i386-linux', 'linux', 'i686', 'i386-linux'], ['aarch64-linux', 'linux', 'aarch64', 'aarch64-linux'],
	['armhf-linux', 'linux', 'armv7l', 'armhf-linux'], ['arm-linux', 'linux', 'armv6l', 'arm-linux'],
	['MSWin32-x64-multi-thread', 'MSWin32', '', 'MSWin32-x64-multi-thread'], ['darwin-thread-multi-2level', 'darwin', 'arm64', 'darwin-arm64'],
	['darwin-thread-multi-2level', 'darwin', 'x86_64', 'darwin-x86_64'], ['powerpc-linux', 'linux', 'ppc', undef],
	['i386-freebsd-64int', 'freebsd', 'amd64', undef], ['MSWin32-x86-multi-thread', 'MSWin32', '', undef]);
for my $a (@A) {
	my $got = Plugins::MaterialSkin::Away::Engine::archFor(@$a[0 .. 2]);
	ok("platform: $a->[0] on $a->[1] ($a->[2]) → " . ($a->[3] // 'none'), (defined $got ? $got : 'none') eq ($a->[3] // 'none'));
}
ok("its address on the pre-release, by build and platform", Plugins::MaterialSkin::Away::Engine::urlFor('78a5dd2', 'x86_64-linux')
	eq 'https://github.com/meltface-80/MusicD-LMS-Remote/releases/download/musicdnet-engine/musicdnet-78a5dd2-x86_64-linux.gz');

my $d = tempdir(CLEANUP => 1);
open(my $fh, '>', "$d/bin") or die; binmode $fh; print {$fh} join('', map { chr($_ % 251) } 0 .. 300000); close $fh;
system("gzip -9n -c '$d/bin' > '$d/bin.gz'") == 0 or die "gzip";
ok("unpacked: the same bytes", Plugins::MaterialSkin::Away::EngineFile::gunzip("$d/bin.gz", "$d/out") && -s "$d/out" == -s "$d/bin" && system('cmp', '-s', "$d/bin", "$d/out") == 0);
my $whole = do { local $/; open(my $g, '<', "$d/bin.gz") or die; binmode $g; <$g> };
open($fh, '>', "$d/bad.gz") or die; binmode $fh; print {$fh} substr($whole, 0, int(length($whole) / 2)); close $fh;
ok("a download cut short: not unpacked, nothing left behind", !Plugins::MaterialSkin::Away::EngineFile::gunzip("$d/bad.gz", "$d/out2") && !-e "$d/out2");
my ($kind, $hex) = Plugins::MaterialSkin::Away::EngineFile::digest("$d/bin");
my $want = $kind eq 'sha256' ? `sha256sum '$d/bin'` : `sha1sum '$d/bin'`;
ok("its digest: $kind, as the system's tool says", $want =~ /^\Q$hex\E\s/);

{ no warnings "once"; $Plugins::MaterialSkin::Away::Engine::PIN = "$FindBin::Bin/../../MaterialSkin/Away/engine.txt"; }
my $pin = Plugins::MaterialSkin::Away::Engine::pinned();
ok("the plugin's own engine.txt reads, with a file for every platform the workflow builds", $pin && $pin->{build}
	&& join(',', sort keys %{ $pin->{files} }) eq 'MSWin32-x64-multi-thread,aarch64-linux,arm-linux,armhf-linux,darwin-arm64,darwin-x86_64,i386-linux,x86_64-linux');

Test::More::done_testing();
