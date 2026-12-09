#!/usr/bin/perl
# Test helper: counts its runs in <out>.runs, writes <out> and an ok answer.
use strict;
use FindBin;
require "$FindBin::Bin/_load.pl";
our %JOB;
my $out = $JOB{out};
open(my $c, '>>', "$out.runs"); print $c "1\n"; close $c;
select(undef, undef, undef, $JOB{wait} || 0);
Plugins::MaterialSkin::Away::HelperFile::writeAtomic($out, "made from $JOB{word}");
Plugins::MaterialSkin::Away::HelperFile::writeResult($out, { ok => 1, word => $JOB{word} });
exit 0;
