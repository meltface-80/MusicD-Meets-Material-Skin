package Plugins::MaterialSkin::Away::Engine;

# THE TAILSCALE ENGINE, FETCHED WHEN AWAY FROM HOME IS SWITCHED ON (Mallard's Engine.pm; the plugin doesn't carry the
# engine, about 9 MB per platform). engine.txt names ONE build of Mallard's musicdnet (kept on the pre-release
# musicdnet-engine under its commit, never replaced) and each platform's file: its sha256 and sha1, zipped and unzipped.
# Only this machine's is downloaded; both checks pass before anything runs. Lyrion's thread only DOWNLOADS (its own
# async HTTP, straight to disk): checking and unpacking run in the engine helper (Helpers/engine.pl, EngineFile.pm).
# NO RACES: one ensure at a time (every caller waits for it), the download lands in "<bin>.gz.part" and the engine is
# renamed into place whole by the helper.
#   parse($text), archFor($binArch, $os, $machine), urlFor($build, $arch)         pure (test/perl/engine.t)
#   ensure($cb)   the engine on disk, checked: $cb->($path) or ->(undef, $why)

use strict;
use File::Path ();
use POSIX ();
use Plugins::MaterialSkin::Away::Helper;

our $BASE = $ENV{MUSICD_ENGINE_BASE} || 'https://github.com/meltface-80/MusicD-LMS-Remote/releases/download/musicdnet-engine';
our $DIR;   # where the engine is kept (a test names its own)
my $log;

sub init { $log = shift }

# ---- pure ---------------------------------------------------------------------------------------------------------------
# engine.txt: "build <sha7>", then the workflow's manifest lines "<bin sha256> <gz sha256> <gz bytes> <arch>[.exe] <bin sha1>
# <gz sha1>". → { build, files => { arch => { bin256, gz256, size, exe, bin1, gz1 } } }; undef when it doesn't read.
sub parse {
	my $text = shift // '';
	my %out = (files => {});
	for my $l (split /\r?\n/, $text) {
		next if $l =~ /^\s*(?:#|$)/;
		if ($l =~ /^build\s+([0-9a-f]{7,40})\s*$/) { $out{build} = $1; next }
		my ($b256, $g256, $size, $name, $b1, $g1) = split ' ', $l;
		return undef unless defined $g1 && $b256 =~ /^[0-9a-f]{64}$/ && $g256 =~ /^[0-9a-f]{64}$/ && $size =~ /^\d+$/
			&& $b1 =~ /^[0-9a-f]{40}$/ && $g1 =~ /^[0-9a-f]{40}$/ && $name =~ /^([A-Za-z0-9_-]+?)(\.exe)?$/;
		$out{files}{$1} = { bin256 => $b256, gz256 => $g256, size => 0 + $size, exe => $2 ? 1 : 0, bin1 => $b1, gz1 => $g1 };
	}
	return $out{build} && %{ $out{files} } ? \%out : undef;
}

# This machine's platform, as the workflow names its builds: from Lyrion's binArch (Slim::Utils::OSDetect details), Perl's
# $^O, and the machine (uname's) where those don't say (a Mac's CPU; a 32-bit Lyrion on a 64-bit PC). Undef: none.
sub archFor {
	my ($binArch, $os, $machine) = map { defined $_ ? $_ : '' } @_;
	return 'MSWin32-x64-multi-thread' if $os eq 'MSWin32' && $binArch =~ /x64|x86_64|amd64/i;
	return $machine =~ /arm64|aarch64/i ? 'darwin-arm64' : 'darwin-x86_64' if $os eq 'darwin';
	return undef unless $os eq 'linux';
	return 'x86_64-linux' if $binArch =~ /^x86_64-linux/ || ($binArch =~ /^i386-linux/ && $machine =~ /x86_64|amd64/);
	return 'i386-linux' if $binArch =~ /^i386-linux/;
	return 'aarch64-linux' if $binArch =~ /^aarch64-linux/;
	return 'armhf-linux' if $binArch =~ /^armhf-linux/;
	return 'arm-linux' if $binArch =~ /^arm-linux/;
	return undef;
}

sub urlFor { my ($build, $arch) = @_; "$BASE/musicdnet-$build-$arch.gz" }

# ---- on disk ------------------------------------------------------------------------------------------------------------
sub dir { $DIR || ((eval { Slim::Utils::Prefs::dir() } || '.') . '/plugin/musicd-away-tailscale') }

our $PIN;   # engine.txt beside this file (a test names its own)
sub pinned {
	my $f = $PIN || do { my $x = __FILE__; $x =~ s{[^/\\]+$}{engine.txt}; $x };
	open(my $fh, '<', $f) or return undef;
	local $/; my $t = <$fh>; close $fh;
	return parse($t);
}

# uname from POSIX: never a shell (`uname -m` would wait on Lyrion's thread).
sub arch {
	my $d = eval { Slim::Utils::OSDetect::details() } || {};
	my $m = $^O eq 'MSWin32' ? '' : ((POSIX::uname())[4] // '');
	return archFor($d->{binArch}, $^O, $m);
}

my @waiting;
# The engine on disk, checked against engine.txt: [cb]->(path), downloading it first when it isn't there; ->(undef, why).
sub ensure {
	my $cb = shift;
	push @waiting, $cb;
	return if @waiting > 1;   # one ensure, however often asked: every caller gets its answer
	my $done = sub { my @r = @_; my @w = @waiting; @waiting = (); $_->(@r) for @w };
	my $pin = pinned() or return $done->(undef, 'this plugin names no engine build');
	my $arch = arch() or return $done->(undef, "there is no Tailscale engine for this system ($^O)");
	my $f = $pin->{files}{$arch} or return $done->(undef, "this build has no engine for $arch");
	return $done->(undef, "away from home needs Lyrion's own perl to run its helpers, which this Lyrion can't")
		unless Plugins::MaterialSkin::Away::Helper::available();
	my $bindir = dir() . '/bin';
	File::Path::mkpath($bindir) unless -d $bindir;
	my $bin = "$bindir/musicdnet-$pin->{build}-$arch" . ($f->{exe} ? '.exe' : '');
	my %sums = (bin => $bin, gz => "$bin.gz.part", size => $f->{size}, bin256 => $f->{bin256}, bin1 => $f->{bin1}, gz256 => $f->{gz256}, gz1 => $f->{gz1});
	my $job = sub {
		my ($mode, $then) = @_;
		Plugins::MaterialSkin::Away::Helper::run({ name => 'engine', key => "engine:$mode", out => "$bindir/$mode", timeout => 120,
			job => { %sums, mode => $mode }, done => $then });
	};
	return $job->('verify', sub { $_[0] ? $done->($bin) : _download($pin, $arch, \%sums, $job, $done) }) if -f $bin;
	_download($pin, $arch, \%sums, $job, $done);
}

# HTTP/1.1 (Lyrion's client asks 1.0 unless told: refused with 426 on the way to GitHub's downloads), followed through
# its redirect to the file, written straight to disk. Lyrion's client calls a body that stops coming "done": the size
# and the checksums (the helper's) are what say it came whole.
sub _download {
	my ($pin, $arch, $sums, $job, $done) = @_;
	my $gz = $sums->{gz};
	unlink $gz;
	my $url = urlFor($pin->{build}, $arch);
	$log->info("Tailscale engine: downloading $url") if $log;
	require HTTP::Request;
	my $req = HTTP::Request->new(GET => $url);
	$req->protocol('HTTP/1.1');
	$req->header(Connection => 'close');
	Slim::Networking::Async::HTTP->new->send_request({ request => $req, saveAs => $gz, Timeout => 300,
		onBody => sub {
			my $code = eval { $_[0]->response->code } || 0;
			if ($code != 200) { unlink $gz; return $done->(undef, "couldn't download the engine: HTTP $code") }
			$job->('install', sub {
				my ($ok, $why) = @_;
				return $done->(undef, $why) unless $ok;
				$log->info("Tailscale engine $pin->{build} for $arch ready") if $log;
				$done->($sums->{bin});
			});
		},
		onError => sub { unlink $gz; $done->(undef, "couldn't download the engine: " . ($_[1] // 'no answer')) } });
}

1;
