package Plugins::MaterialSkin::Away::Helper;

# LYRION'S SIDE OF THE HELPER PROGRAMS (CLAUDE.md, "Lyrion's single thread"; Mallard's IndexJob.pm, made general).
# Work that takes time — Opus made from a track, the Tailscale engine checked and unpacked — never runs on Lyrion's one
# thread: a helper (Helpers/<name>.pl) runs it, started with Lyrion's own perl ($^X, as Lyrion starts its scanner) by
# Proc::Background, and Lyrion looks every half second, one timer a job, whether it has ended. NO RACES:
#   - ONE JOB A KEY: asked again for a key whose job runs, the caller waits for that job; nothing is started twice.
#   - ONE ANSWER EACH: every waiter is called once, after the program has ENDED, never while it may still write.
#   - NOTHING HALF-READ: the helper writes its files under a temporary name and renames them (HelperFile.pm); its
#     answer ("<out>.result") is read only once the program has exited.
#   - A GENERATION per job: a timer left from a job that was cancelled or timed out finds a newer job under its key and
#     does nothing.
# Wherever Lyrion's perl can't run a script (Windows' Lyrion is one packed program), available() is 0 and the caller
# does without.
#   available()                       whether helpers can run here
#   run({ name, key, job, out, timeout, done })   [done]->(ok, why, result) once; [job] goes into the job file with
#                                     Lyrion's @INC (inc) and [out] (where the helper writes)
#   cancel($key), busy(), stopAll()
#   end($proc[, $signal])             any program of ours stopped (KILL unless told) and reaped later, never waited for

use strict;
use Time::HiRes ();
use Plugins::MaterialSkin::Away::HelperFile;

use constant POLL_S => 0.5;

my %jobs;     # key → { gen, proc, waiters, started, timeout, file, out, name }
my $gen = 0;
our $DIR;     # where job files go (Lyrion's cache folder; a test names its own)
our $PERL = $^X;
our $SCRIPTS = do { my $x = __FILE__; $x =~ s{[^/\\]+$}{Helpers}; $x };

sub available { return $PERL && $PERL =~ /perl[^\/\\]*$/i ? 1 : 0 }

sub _dir {
	my $d = $DIR || ((eval { Slim::Utils::Prefs::preferences('server')->get('cachedir') } || '/tmp') . '/musicd-away-jobs');
	mkdir $d unless -d $d;
	return $d;
}

sub busy { 0 + keys %jobs }

sub run {
	my $o = shift;
	my ($key, $done) = ($o->{key}, $o->{done});
	if (my $j = $jobs{$key}) { push @{ $j->{waiters} }, $done; return }
	return $done->(0, 'helper programs cannot run on this system') unless available();
	my $script = "$SCRIPTS/$o->{name}.pl";
	return $done->(0, "no helper $o->{name}") unless -f $script;
	my $n = ++$gen;
	my $file = _dir() . "/$o->{name}-$$-$n.job";
	my %job = (%{ $o->{job} || {} }, out => $o->{out}, inc => [ grep { defined && !ref } @INC ]);
	unlink "$o->{out}.result";
	return $done->(0, "couldn't write the job") unless Plugins::MaterialSkin::Away::HelperFile::writeJob($file, \%job);
	my $proc = eval {
		require Proc::Background;
		my @args = ($PERL, $script, $file);
		$^O eq 'MSWin32' ? Proc::Background->new(join ' ', map { qq{"$_"} } @args) : Proc::Background->new(@args);
	};
	unless ($proc) { unlink $file; return $done->(0, "couldn't start the helper: " . ($@ || 'no process')) }
	my $j = $jobs{$key} = { gen => $n, key => $key, proc => $proc, waiters => [$done], started => Time::HiRes::time(),
		timeout => $o->{timeout} || 600, file => $file, out => $o->{out}, name => $o->{name} };
	Slim::Utils::Timers::setTimer($j, Time::HiRes::time() + POLL_S, \&_poll);
}

sub _poll {
	my $j = shift;
	my $now = $jobs{ $j->{key} };
	return unless $now && $now->{gen} == $j->{gen};   # cancelled, or a newer job holds the key: not ours to finish
	if ($j->{proc}->alive) {
		return Slim::Utils::Timers::setTimer($j, Time::HiRes::time() + POLL_S, \&_poll) if Time::HiRes::time() - $j->{started} < $j->{timeout};
		_kill($j->{proc});
		return _finish($j, 0, "the $j->{name} helper took longer than $j->{timeout} s");
	}
	my $code = $j->{proc}->exit_code;
	my $r = Plugins::MaterialSkin::Away::HelperFile::readResult($j->{out}) || {};
	my $ok = !$code && $r->{ok} ? 1 : 0;
	my $why = $ok ? undef : ($r->{why} || ($code ? "the $j->{name} helper ended $code" : "the $j->{name} helper said nothing"));
	_finish($j, $ok, $why, $r);
}

sub _finish {
	my ($j, $ok, $why, $r) = @_;
	delete $jobs{ $j->{key} };
	Slim::Utils::Timers::killTimers($j, \&_poll);
	unlink $j->{file}, "$j->{out}.result";
	for my $w (@{ $j->{waiters} }) { eval { $w->($ok, $why, $r || {}); 1 } or warn "helper $j->{name}: $@" }
}

sub cancel {
	my $key = shift;
	my $j = $jobs{ $key // '' } or return 0;
	_kill($j->{proc});
	_finish($j, 0, 'cancelled');
	return 1;
}

sub stopAll { cancel($_) for keys %jobs }

# A program stopped at once (never Proc::Background's die, which sleeps between its signals on Lyrion's thread), and
# looked at every few seconds after until it is gone, so it leaves no zombie behind. One asked to stop gently (TERM: the
# Tailscale engine leaves its tailnet tidily) and still there after $GRACE seconds is killed.
our $GRACE = 10;
my @reap;   # [proc, when it was told]
sub end { _kill(@_) }
sub _kill {
	my ($proc, $signal) = @_;
	return unless $proc && $proc->alive;
	kill $signal || 'KILL', $proc->pid;
	push @reap, [$proc, Time::HiRes::time()];
	Slim::Utils::Timers::killTimers(undef, \&_reap);
	Slim::Utils::Timers::setTimer(undef, Time::HiRes::time() + 2, \&_reap);
}
sub _reap {
	my $now = Time::HiRes::time();
	@reap = grep { $_->[0]->alive } @reap;
	for (grep { $now - $_->[1] >= $GRACE } @reap) { kill 'KILL', $_->[0]->pid; $_->[1] = $now }
	Slim::Utils::Timers::killTimers(undef, \&_reap);
	Slim::Utils::Timers::setTimer(undef, $now + 2, \&_reap) if @reap;
}

1;
