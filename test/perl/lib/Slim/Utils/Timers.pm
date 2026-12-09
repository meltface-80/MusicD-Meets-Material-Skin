package Slim::Utils::Timers;

# A stand-in for Lyrion's timers in the tests: nothing fires by itself. A test moves the clock on with run($secs), which
# fires every timer due by then, in order, as Lyrion's loop would (a timer set while firing fires too if it is due).

use strict;

our @T;   # [at, obj, code, args]
my $seq = 0;

sub setTimer { my ($obj, $at, $code, @args) = @_; push @T, [$at, $obj, $code, \@args, ++$seq]; return $T[-1] }

sub killTimers {
	my ($obj, $code) = @_;
	my $n = @T;
	@T = grep { !((defined $obj ? (defined $_->[1] && $_->[1] eq $obj) : !defined $_->[1]) && $_->[2] == $code) } @T;
	return $n - @T;
}

sub pending { 0 + @T }

# Fire every timer due within [secs] of now (Time::HiRes::time, which a test may also move with its own clock).
sub run {
	my $secs = shift || 0;
	my $until = Time::HiRes::time() + $secs;
	while (1) {
		my ($next) = sort { $a->[0] <=> $b->[0] || $a->[4] <=> $b->[4] } grep { $_->[0] <= $until } @T;
		last unless $next;
		@T = grep { $_ != $next } @T;
		$next->[2]->($next->[1], @{ $next->[3] });
	}
}

sub clear { @T = () }

1;
