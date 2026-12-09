#!/usr/bin/perl
# A DOWNLOAD AS IT ARRIVES (Mallard's Opus.pm FEED step, made a file): the first step of a fed Opus pipeline. Writes to
# stdout every byte of [part] (a download still coming) and then of [final] (what it is renamed to when whole), from
# where it got to, until all of it is read. Exit 0 once [final] is there and read to its end; 1 when the download is
# given up (both gone after it started, or neither there for 30 s) or nothing new comes for 90 s.
#   perl feed.pl <part> <final>
use strict;

$| = 1;
binmode STDOUT;
my ($part, $final) = @ARGV;
exit 2 unless defined $part && defined $final;
my ($at, $heard) = (0, time);
while (1) {
	my $got = 0;
	for my $f ($part, $final) {
		next unless -e $f;
		if (open(my $h, '<', $f)) {
			binmode $h;
			seek($h, $at, 0);
			while ((my $n = read($h, my $b, 65536)) > 0) { print $b or exit 1; $at += $n; $got = 1 }
			close $h;
		}
		last;
	}
	if (!-e $part) {
		exit 0 if -e $final && -s $final == $at;
		exit 1 if !-e $final && ($at || time - $heard > 30);
	}
	if ($got) { $heard = time } elsif (time - $heard > 90) { exit 1 }
	select(undef, undef, undef, 0.2) unless $got;
}
