#!/usr/bin/perl
# Opus for the phone away (Opus.pm, OggGain.pm, Helpers/opus.pl, Helpers/feed.pl): the programs in order, the sh line
# that reports each step, the header gain raised with a good CRC, and the helper keeping a file only when every step
# ended well.
use strict;
use warnings;
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;
use File::Temp qw(tempdir);
use Time::HiRes ();
use Slim::Utils::Timers;
use Plugins::MaterialSkin::Away::HelperFile;
use Plugins::MaterialSkin::Away::OggGain;
use Plugins::MaterialSkin::Away::Opus;

my $O = 'Plugins::MaterialSkin::Away::Opus';
my $HF = 'Plugins::MaterialSkin::Away::HelperFile';
my $tmp = tempdir(CLEANUP => 1);

subtest 'the chain' => sub {
	my $c = $O->can('chain')->('flc', '/m/a.flac', 128, 1, 1);
	is_deeply([map { $_->[0] } @$c], ['sox', 'mallarddsp', 'opusenc'], 'FLAC: sox decodes, mallarddsp resamples, opusenc');
	is_deeply($c->[0], ['sox', '-q', '-t', 'flac', '/m/a.flac', '-t', 'wav', '-e', 'floating-point', '-b', '64', '-'], '…sox to 64-bit float, no effect');
	is_deeply($c->[1], ['mallarddsp', '-g', '-3', '-r', '48000'], '…the headroom and 48 kHz in mallarddsp');
	ok((grep { $_ eq '128' } @{ $c->[2] }) && (grep { $_ eq 'MALLARD=f64' } @{ $c->[2] }), '…128 kbps, marked f64');
	$c = $O->can('chain')->('alc', '/m/a.m4a', 0, 1, 0);
	is_deeply([map { $_->[0] } @$c], ['faad', 'sox', 'opusenc'], 'ALAC without mallarddsp: faad, sox, opusenc');
	ok((grep { $_ eq 'gain' } @{ $c->[1] }) && (grep { $_ eq '256' } @{ $c->[2] }), '…sox takes the headroom; 256 kbps by default');
	is($O->can('chain')->('xyz', '/m/a'), undef, 'a type nothing reads: no chain');
	my $f = $O->can('fedChain')->('flc', '/c/x.part', '/c/x', 96, 1, 1);
	is_deeply($f->[0], ['feed', '/c/x.part', '/c/x'], 'fed: feed.pl first, with the download\'s two names');
	is($O->can('fedChain')->('alc', 'a', 'b'), undef, 'only FLAC and MP3 are fed');
};

subtest 'forms and bitrates' => sub {
	is($O->can('bitrate')->($_->[0]), $_->[1], "bitrate " . ($_->[0] // "none")) for ['96', 96], [128, 128], [256, 256], ['loud', 256], [undef, 256];
	is($O->can('kbpsOf')->('opus', 96), 96, 'q=opus kbps=96');
	is($O->can('kbpsOf')->('orig', 96), 0, 'anything else: the file');
	is($O->can('form')->(0), 'orig', 'form of the file');
	is($O->can('form')->(256), 'opus', 'form of 256');
	is($O->can('form')->(128), 'opus128', 'form of 128');
};

subtest 'the sh line' => sub {
	my $find = sub { $_[0] eq 'feed' ? ('/usr/bin/perl', '/p/feed.pl') : "/bin/$_[0]" };
	my $l = $O->can('line')->([['sox', 'a b.flac'], ['opusenc', '-']], '/o/x.part', $find, '/o/x.st');
	is($l, "{ { /bin/sox 'a b.flac'; echo \$? > /o/x.st1; } | /bin/opusenc - > /o/x.part; } 2> /o/x.sterr", 'each step but the last reports; errors kept; quoted');
	is($O->can('line')->([['feed', 'p', 'f']], undef, $find, undef), '/usr/bin/perl /p/feed.pl p f', 'a program with its own arguments in front');
	is($O->can('line')->([['missing']], undef, sub { undef }, undef), undef, 'a program missing: no line');
	is($O->can('quote')->("it's"), q{'it'\''s'}, 'a quote in a name');
};

# An Ogg page: header (27), segment table, body.
sub page {
	my ($body, $flags) = @_;
	my @seg; my $n = length $body; while ($n >= 255) { push @seg, 255; $n -= 255 } push @seg, $n;
	my $p = 'OggS' . "\0" . chr($flags // 2) . ("\0" x 8) . pack('V', 7) . pack('V', 0) . "\0\0\0\0" . chr(scalar @seg) . join('', map { chr } @seg) . $body;
	substr($p, 22, 4) = pack('V', Plugins::MaterialSkin::Away::OggGain::crc($p));
	return $p;
}
sub head { my $g = shift; 'OpusHead' . chr(1) . chr(2) . pack('v', 312) . pack('V', 48000) . pack('v', $g & 65535) . chr(0) }

# Ogg's CRC the slow way, one bit at a time, to hold the table-driven one to.
sub slowCrc { my $c = 0; for my $b (map { ord } split //, shift) { $c ^= $b << 24; for (1 .. 8) { $c = $c & 0x80000000 ? (($c << 1) ^ 0x04c11db7) & 0xffffffff : ($c << 1) & 0xffffffff } } $c }

subtest 'the header gain' => sub {
	is(Plugins::MaterialSkin::Away::OggGain::crc('123456789'), slowCrc('123456789'), 'the CRC is Ogg\'s');
	my $tags = page('OpusTags' . ('x' x 300), 0);
	my $in = page(head(-256)) . $tags . 'audio';
	my $r = Plugins::MaterialSkin::Away::OggGain::raiser(768);
	my $got = join '', (map { $r->($_) } unpack('(a5)*', $in)), $r->(undef);   # five bytes at a time
	is(length $got, length $in, 'nothing lost or added');
	my $g = unpack('v', substr($got, 28 + 16, 2)); $g -= 65536 if $g >= 32768;
	is($g, 512, 'the gain: -1 dB + 3 dB = +2 dB (Q7.8)');
	my $p = substr($got, 0, 28 + 19);
	my $want = unpack('V', substr($p, 22, 4));
	substr($p, 22, 4) = "\0\0\0\0";
	is($want, slowCrc($p), 'its CRC written again');
	is(substr($got, 28 + 19), $tags . 'audio', 'the rest untouched');
	my $not = 'not ogg at all, a long enough piece of something else';
	my $r2 = Plugins::MaterialSkin::Away::OggGain::raiser(768);
	is(join('', $r2->($not), $r2->(undef)), $not, 'anything else passes as it is');
};

# The helper itself, run as Lyrion runs it, with stand-in pipelines.
$Plugins::MaterialSkin::Away::Helper::DIR = "$tmp/jobs";
sub runOpus {
	my ($line, $steps, $out) = @_;
	my @got;
	Plugins::MaterialSkin::Away::Helper::run({ name => 'opus', key => "opus:$out", out => $out,
		job => { line => $line, status => "$out.st", steps => $steps, raise => 768 }, done => sub { push @got, [@_] } });
	my $end = Time::HiRes::time() + 10;
	while (!@got && Time::HiRes::time() < $end) { select(undef, undef, undef, 0.05); Slim::Utils::Timers::run(0) }
	return $got[0];
}

subtest 'the helper' => sub {
	my $src = "$tmp/in.opus";
	$HF->can('writeAtomic')->($src, page(head(0)) . 'audio');
	my $out = "$tmp/good.opus";
	my $r = runOpus("{ { cat $src; echo \$? > $out.st1; } | cat; } 2> $out.sterr", 2, $out);
	is($r->[0], 1, 'every step well: kept');
	my $made = $HF->can('readText')->($out);
	is(unpack('v', substr($made, 28 + 16, 2)), 768, '…with its gain raised');
	ok(!-e "$out.part" && !-e "$out.st1" && !-e "$out.sterr", '…nothing left beside it');

	my $bad = "$tmp/bad.opus";
	$r = runOpus("{ { cat $src; echo 'decoder broke' >&2; false; echo \$? > $bad.st1; } | cat; } 2> $bad.sterr", 2, $bad);
	is($r->[0], 0, 'a step that failed: not kept, though the last step made something');
	like($r->[1], qr/step 1 ended 1 — decoder broke/, '…which step, and what it said');
	ok(!-e $bad && !-e "$bad.part", '…no file, no part');

	my $none = "$tmp/none.opus";
	$r = runOpus("{ true; } 2> $none.sterr", 1, $none);
	is($r->[0], 0, 'nothing made: not kept');
	like($r->[1], qr/nothing was made/, '…said so');
};

subtest 'feed.pl reads a download as it comes' => sub {
	my ($part, $final) = ("$tmp/dl.part", "$tmp/dl");
	$HF->can('writeAtomic')->($part, 'first ');
	my $pid = open(my $fh, '-|', $^X, "$FindBin::Bin/../../MaterialSkin/Away/Helpers/feed.pl", $part, $final) or die;
	select(undef, undef, undef, 0.4);
	open(my $a, '>>', $part) or die; print $a 'second'; close $a;
	select(undef, undef, undef, 0.4);
	rename($part, $final) or die;
	local $/; my $got = <$fh>;
	close $fh;
	is($got, 'first second', 'every byte, once, across the rename');
	is($? >> 8, 0, 'ended well once the whole file was read');
};

done_testing;
