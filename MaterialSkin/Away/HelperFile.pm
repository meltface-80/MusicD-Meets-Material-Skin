package Plugins::MaterialSkin::Away::HelperFile;

# THE FILES BETWEEN LYRION AND ITS HELPER PROGRAMS (CLAUDE.md, "Lyrion's single thread"). Lyrion's side (Helper.pm)
# writes a job file and starts a helper (Helpers/*.pl) with its own perl; the helper writes its answer beside the job.
# Nothing is ever read half-written: every file goes to "<path>.tmp" first and is renamed into place, which is atomic on
# one filesystem, so a reader sees the old file, the new one, or none, never a piece. Pure Perl, no Lyrion: the helpers
# load it too.
#   writeAtomic($path, $text)   1 when [path] holds [text], 0 when it couldn't be written (nothing left behind)
#   readText($path)             the file's bytes, undef when there is none
#   writeJob($path, \%job)      a job file: lines "<key>\t<value>"; a list is one line per value
#   readJob($path)              the job back: { key => value }, lists ({inc}, {arg}) as array refs; undef when unreadable
#   writeResult($out, \%r)      the helper's answer, "<out>.result": ok, why, and anything else it says
#   readResult($out)            that answer back as a hash, undef when the helper wrote none

use strict;

my %LIST = (inc => 1, arg => 1);   # keys that may repeat: Lyrion's @INC, a program's arguments

sub writeAtomic {
	my ($path, $text) = @_;
	my $tmp = "$path.tmp";
	my $fh;
	open($fh, '>', $tmp) or return 0;
	binmode $fh;
	my $ok = print {$fh} $text;
	$ok = close($fh) && $ok;
	return 1 if $ok && rename($tmp, $path);
	unlink $tmp;
	return 0;
}

sub readText {
	my $path = shift;
	open(my $fh, '<', $path) or return undef;
	binmode $fh;
	local $/;
	my $t = <$fh>;
	close $fh;
	return defined $t ? $t : '';
}

# A value as one line: tabs and line ends can't be in it (they are the file's own), so they are refused.
sub _clean { my $v = shift; return undef if !defined $v || ref $v || $v =~ /[\t\r\n]/; return $v }

sub _lines {
	my $h = shift;
	my @l;
	for my $k (sort keys %$h) {
		next unless $k =~ /^[A-Za-z0-9_]+$/;
		my $v = $h->{$k};
		for my $one (ref $v eq 'ARRAY' ? @$v : ($v)) {
			my $c = _clean($one);
			push @l, "$k\t$c" if defined $c;
		}
	}
	return join('', map { "$_\n" } @l);
}

sub _parse {
	my $t = shift;
	return undef unless defined $t;
	my %h;
	for my $l (split /\n/, $t) {
		$l =~ s/\r$//;
		my ($k, $v) = split /\t/, $l, 2;
		next unless defined $v && length $k;
		if ($LIST{$k}) { push @{ $h{$k} }, $v } else { $h{$k} = $v }
	}
	return \%h;
}

sub writeJob { my ($path, $job) = @_; writeAtomic($path, _lines($job)) }
sub readJob { _parse(readText(shift)) }

# A helper's words (an error from a program) may run over lines: they are made one.
sub _flat { my $v = shift; return $v if !defined $v || ref $v; $v =~ s/[\t\r\n]+/ /g; return $v }

sub writeResult {
	my ($out, $r) = @_;
	my %flat = map { ($_ => _flat($r->{$_})) } keys %$r;
	return writeAtomic("$out.result", _lines({ %flat, ok => $r->{ok} ? 1 : 0 }));
}
sub readResult { _parse(readText("$_[0].result")) }

1;
