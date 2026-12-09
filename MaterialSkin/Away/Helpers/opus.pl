#!/usr/bin/perl
# THE OPUS HELPER (Opus.pm make): runs the job's pipeline (decoder | sox | mallarddsp | opusenc, one sh line Opus.pm
# built) OFF Lyrion's thread, raises the Ogg Opus header gain as the bytes come out (OggGain.pm), writes "<out>.part" and
# renames it to <out> once every step has ended well. Its answer is "<out>.result" (HelperFile.pm).
#   perl opus.pl <job file>     job: inc (Lyrion's @INC), out, line, status, steps, raise (Q7.8)
use strict;

BEGIN {   # Lyrion's @INC first, from the job, so the plugin's modules (and Lyrion's bundled ones) load
	if (open(my $fh, '<', $ARGV[0] // '')) { unshift @INC, map { /^inc\t(.*?)\r?$/ ? $1 : () } <$fh>; close $fh }
}
use Plugins::MaterialSkin::Away::HelperFile;
use Plugins::MaterialSkin::Away::OggGain;

my $HF = 'Plugins::MaterialSkin::Away::HelperFile';
my $job = $HF->can('readJob')->($ARGV[0] // '') or exit 2;
my $out = $job->{out} or exit 2;
my $part = "$out.part";
my ($status, $steps) = ($job->{status}, int($job->{steps} || 1));
my @statusFiles = $status ? ((map { "$status$_" } 1 .. $steps - 1), "${status}err") : ();

sub finish {
	my ($ok, $why) = @_;
	my $said = '';
	if (!$ok && $status && defined(my $e = $HF->can('readText')->("${status}err"))) {
		($said = $e) =~ s/\s+/ /g; $said =~ s/^ | $//g; $said = substr($said, -300) if length $said > 300;
	}
	unlink $part unless $ok;
	unlink @statusFiles;
	$HF->can('writeResult')->($out, { ok => $ok, ($ok ? () : (why => $why . (length $said ? " — $said" : ''))) });
	exit($ok ? 0 : 1);
}

unlink $part, @statusFiles;
open(my $pipe, '-|', '/bin/sh', '-c', $job->{line} // 'false') or finish(0, "couldn't start the pipeline: $!");
binmode $pipe;
open(my $o, '>', $part) or finish(0, "couldn't write $part: $!");
binmode $o;
my $raise = Plugins::MaterialSkin::Away::OggGain::raiser($job->{raise});
my $wrote = 1;
while (read($pipe, my $b, 65536)) { my $w = $raise->($b); $wrote &&= print {$o} $w if length $w }
my $rest = $raise->(undef);
$wrote &&= print {$o} $rest if length $rest;
close $pipe;
my $code = $? >> 8;
close($o) or $wrote = 0;

finish(0, "the encoder ended $code") if $code;
for my $n (1 .. $steps - 1) {
	my $c = $HF->can('readText')->("$status$n") // '';
	$c =~ s/\s+//g;
	finish(0, "step $n ended " . (length $c ? $c : 'without saying')) unless $c eq '0';
}
finish(0, "couldn't write all of it") unless $wrote;
finish(0, 'nothing was made') unless -s $part;
finish(0, "couldn't keep it: $!") unless rename($part, $out);
finish(1);
