#!/usr/bin/perl
# THE ENGINE HELPER (Engine.pm ensure): the Tailscale engine checked against engine.txt, or a finished download checked,
# unpacked and put in place, OFF Lyrion's thread (EngineFile.pm). Its answer is "<out>.result" (HelperFile.pm).
#   perl engine.pl <job file>     job: inc (Lyrion's @INC), out, mode (verify|install), bin, gz, size, bin256, bin1, gz256, gz1
use strict;

BEGIN {   # Lyrion's @INC first, from the job, so the plugin's modules (and Lyrion's bundled ones) load
	if (open(my $fh, '<', $ARGV[0] // '')) { unshift @INC, map { /^inc\t(.*?)\r?$/ ? $1 : () } <$fh>; close $fh }
}
use Plugins::MaterialSkin::Away::HelperFile;
use Plugins::MaterialSkin::Away::EngineFile;

my $HF = 'Plugins::MaterialSkin::Away::HelperFile';
my $job = $HF->can('readJob')->($ARGV[0] // '') or exit 2;
my $out = $job->{out} or exit 2;
my $mode = $job->{mode} // '';
my ($ok, $why) = $mode eq 'verify' ? Plugins::MaterialSkin::Away::EngineFile::verify($job)
	: $mode eq 'install' ? Plugins::MaterialSkin::Away::EngineFile::install($job)
	: (0, "no such engine job: $mode");
$HF->can('writeResult')->($out, { ok => $ok ? 1 : 0, ($ok ? () : (why => $why)) });
exit($ok ? 0 : 1);
