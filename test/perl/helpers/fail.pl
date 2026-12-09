#!/usr/bin/perl
# Test helper: fails, saying why when the job asks it to.
use strict;
use FindBin;
require "$FindBin::Bin/_load.pl";
our %JOB;
Plugins::MaterialSkin::Away::HelperFile::writeResult($JOB{out}, { ok => 0, why => "it broke\non two lines" }) if $JOB{say};
exit 3;
