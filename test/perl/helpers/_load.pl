# Shared by the test helpers: the job file read as a real helper reads it (its inc first, then HelperFile.pm).
use strict;
our (%JOB);
BEGIN {
	my $f = $ARGV[0];
	open(my $fh, '<', $f) or exit 9;
	my @inc = map { /^inc\t(.*)$/ ? $1 : () } <$fh>;
	close $fh;
	unshift @INC, @inc;
	require Plugins::MaterialSkin::Away::HelperFile;
	%JOB = %{ Plugins::MaterialSkin::Away::HelperFile::readJob($f) };
}
1;
