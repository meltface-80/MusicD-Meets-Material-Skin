package Plugins::MaterialSkin::Away::Opus;

# OPUS FOR THE PHONE AWAY FROM HOME (Mallard's Opus.pm, the owner's own: its chain, its headroom and its 64-bit float way
# kept as they are). Lyrion has no Opus encoder, so the plugin brings its own (Bin/<arch>/opusenc and mallarddsp, Mallard's
# builds, beside Lyrion's own sox, faad and mac; Lyrion's findbin finds them). A track is made 48 kHz from float, two
# channels, VBR Ogg Opus at 256 kbps, or 128 or 96 when the phone asks for less.
#   chain($type, $file, $kbps, $room, $f64)   the programs, each [bin, args…], in order (pure: test/perl/opus.t)
#   fedChain($type, $part, $final, $kbps, $room, $f64)   the same read from a growing download (FLAC, MP3: sox reads a
#                                             pipe); its first step is ['feed', part, final]: Helpers/feed.pl
#   line($chain, $out, $find, $status)        the chain as one sh line into [out], each step's exit code in "<status><n>"
#   make($type, $file, $out, $done, $feed, $kbps)   made in the background by Helpers/opus.pl: $done->(1) once [out] is
#                                             whole, ->(0, why) if not; [feed] = [part, final] reads that download as it comes
#   bitrate($kbps), kbpsOf($q, $kbps), form($kbps), canMake($type), canFeed($type), available(), HEADROOM_DB
# ON LYRION'S THREAD ONLY THE CHEAP PART: finding the programs and writing the job. The pipeline, the header gain
# (OggGain.pm) and the checks run in the helper, which writes "<out>.part" and renames it to [out] when it is whole.
# HEADROOM (owner, item 178): the level goes down HEADROOM_DB before the resampler and the file's header gain says it
# back. 64-BIT FLOAT (owner, item 184): sox only decodes, to 64-bit float WAV; mallarddsp turns it down and resamples to
# 48 kHz in 64-bit float, and opusenc marks the file MALLARD=f64. Without mallarddsp, sox does both, unmarked.
# Wherever helpers can't run (Helper::available: Windows' packed Lyrion), there is no Opus: the phone plays the file.

use strict;
use Plugins::MaterialSkin::Away::Helper;

# What sox reads itself, by Lyrion's content type; the rest have a decoder in front.
my %SOX = (flc => 'flac', mp3 => 'mp3', ogg => 'ogg', ops => 'opus', wav => 'wav', aif => 'aiff', wvp => 'wv', dsf => 'dsf', dff => 'dff');
my %DECODE = (
	alc  => sub { [ 'faad', '-q', '-w', '-f', '1', $_[0] ] },   # ALAC: WAV at its own depth
	alcx => sub { [ 'faad', '-q', '-w', '-f', '1', $_[0] ] },
	mp4  => sub { [ 'faad', '-q', '-w', '-f', '1', '-b', '4', $_[0] ] },   # AAC: WAV, float
	mp4x => sub { [ 'faad', '-q', '-w', '-f', '1', '-b', '4', $_[0] ] },
	aac  => sub { [ 'faad', '-q', '-w', '-f', '1', '-b', '4', $_[0] ] },
	ape  => sub { [ 'mac', $_[0], '-', '-d' ] },
);
my @SOX_OUT = ('-t', 'wav', '-e', 'floating-point', '-b', '32', '-', 'channels', '2', 'rate', '-v', '48000');
use constant HEADROOM_DB => 3;
sub _soxOut { $_[0] ? (@SOX_OUT[0 .. 6], 'gain', '-' . HEADROOM_DB, @SOX_OUT[7 .. $#SOX_OUT]) : @SOX_OUT }
my @F64_OUT = ('-t', 'wav', '-e', 'floating-point', '-b', '64', '-');
sub _out { my ($room, $f64) = @_; $f64 ? @F64_OUT : _soxOut($room) }
sub _dsp { [ 'mallarddsp', ($_[0] ? ('-g', '-' . HEADROOM_DB) : ()), '-r', '48000' ] }
use constant MARK => 'MALLARD=f64';

# AWAY STREAMING'S BITRATES (owner, item 177): 256 kbps (the default), 128 or 96 — all 24/48.
sub bitrate { my $k = shift; $k = defined $k && "$k" =~ /^\s*(\d+)/ ? 0 + $1 : 0; ($k == 96 || $k == 128) ? $k : 256 }
sub _enc { my ($kbps, $f64) = @_; ('--quiet', '--bitrate', '' . bitrate($kbps), '--vbr', ($f64 ? ('--comment', MARK) : ()), '-') }
# A request's form ([q] "opus", [kbps] 96|128|256): 0 for the file itself, else the Opus bitrate.
sub kbpsOf { my ($q, $kbps) = @_; (defined $q && $q eq 'opus') ? bitrate($kbps) : 0 }
# The form's name, as the phone reports it: "orig", "opus" (256), "opus128", "opus96".
sub form { my $k = shift; return 'orig' unless $k; my $b = bitrate($k); $b == 256 ? 'opus' : "opus$b" }

sub canMake { my $t = lc(shift // ''); exists $SOX{$t} || exists $DECODE{$t} }
# Whether Opus can be made here at all: helpers run, and Lyrion finds sox and the plugin's opusenc.
sub available { Plugins::MaterialSkin::Away::Helper::available() && eval { Slim::Utils::Misc::findbin('opusenc') && Slim::Utils::Misc::findbin('sox') } ? 1 : 0 }
sub canFeed { my $t = lc(shift // ''); ($t eq 'flc' || $t eq 'mp3') ? 1 : 0 }

sub chain {
	my ($type, $file, $kbps, $room, $f64) = @_;
	$type = lc($type // '');
	my @c;
	if (my $s = $SOX{$type}) { push @c, [ 'sox', '-q', '-t', $s, $file, _out($room, $f64) ] }
	elsif (my $d = $DECODE{$type}) { push @c, $d->($file), [ 'sox', '-q', '-t', 'wav', '-', _out($room, $f64) ] }
	else { return undef }
	push @c, _dsp($room) if $f64;
	push @c, [ 'opusenc', _enc($kbps, $f64), '-' ];
	return \@c;
}

sub fedChain {
	my ($type, $part, $final, $kbps, $room, $f64) = @_;
	return undef unless canFeed($type);
	my $s = $SOX{ lc $type };
	return [ [ 'feed', $part, $final ], [ 'sox', '-q', '-t', $s, '-', _out($room, $f64) ], ($f64 ? _dsp($room) : ()), [ 'opusenc', _enc($kbps, $f64), '-' ] ];
}

# One argument for sh: as is when plain, else in single quotes.
sub quote {
	my $a = shift;
	return $a if $a =~ m{^[A-Za-z0-9_./:=+,-]+$};
	(my $q = $a) =~ s/'/'\\''/g;
	return "'$q'";
}

# [chain] as one sh line, each program at the path [find] gives (a list: a program with its own arguments in front, as
# perl and feed.pl) — undef when one is missing. Each program but the last writes its exit code to "<status><n>", and
# every program's errors go to "<status>err": a pipeline's own exit code is only its last program's, and a decoder that
# stopped half-way would otherwise leave half a track looking whole. With no [out], the line writes to its stdout.
sub line {
	my ($chain, $out, $find, $status) = @_;
	my @parts;
	my $n = 0;
	for my $c (@$chain) {
		my ($bin, @args) = @$c;
		my @path = $find->($bin) or return undef;
		return undef unless defined $path[0] && length $path[0];
		my $cmd = join(' ', map { quote($_) } @path, @args);
		$n++;
		$cmd = '{ ' . $cmd . '; echo $? > ' . quote("$status$n") . '; }' if $status && $n < @$chain;
		push @parts, $cmd;
	}
	my $line = join(' | ', @parts) . (defined $out ? ' > ' . quote($out) : '');
	return $status ? '{ ' . $line . '; } 2> ' . quote("${status}err") : $line;
}

# The programs, as Lyrion finds them (its Bin folders, the plugin's included), and feed.pl with Lyrion's perl.
sub _find {
	my $bin = shift;
	return ($Plugins::MaterialSkin::Away::Helper::PERL, "$Plugins::MaterialSkin::Away::Helper::SCRIPTS/feed.pl") if $bin eq 'feed';
	return Slim::Utils::Misc::findbin($bin);
}

sub make {
	my ($type, $file, $out, $done, $feed, $kbps) = @_;
	return $done->(1) if -s $out;
	return $done->(0, 'Opus cannot be made on this system') unless Plugins::MaterialSkin::Away::Helper::available();
	my $f64 = Slim::Utils::Misc::findbin('mallarddsp') ? 1 : 0;
	my $chain = ($feed ? fedChain($type, @$feed, $kbps, 1, $f64) : chain($type, $file, $kbps, 1, $f64))
		or return $done->(0, 'no way to make Opus of ' . ($type // '?'));
	my $status = "$out.st";
	my $line = line($chain, undef, \&_find, $status)
		or return $done->(0, 'a program is missing (' . join(', ', map { $_->[0] } @$chain) . ')');
	Plugins::MaterialSkin::Away::Helper::run({ name => 'opus', key => "opus:$out", out => $out, timeout => 30 * 60,
		job => { line => $line, status => $status, steps => scalar @$chain, raise => HEADROOM_DB * 256 },
		done => sub { my ($ok, $why) = @_; $done->($ok && -s $out ? 1 : 0, $ok ? ($ok && -s $out ? undef : 'nothing was made') : $why) } });
}

1;
