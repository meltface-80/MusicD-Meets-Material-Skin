#!/usr/bin/perl
# The helper programs (Helper.pm, HelperFile.pm): one job a key, one answer each, nothing half-read, a job that runs
# too long stopped, a cancelled job's late timer harmless.
use strict;
use warnings;
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;
use File::Temp qw(tempdir);
use Time::HiRes ();
use Slim::Utils::Timers;
use Plugins::MaterialSkin::Away::HelperFile;
use Plugins::MaterialSkin::Away::Helper;

my $HF = 'Plugins::MaterialSkin::Away::HelperFile';
my $H = 'Plugins::MaterialSkin::Away::Helper';
my $tmp = tempdir(CLEANUP => 1);
$Plugins::MaterialSkin::Away::Helper::DIR = "$tmp/jobs";
$Plugins::MaterialSkin::Away::Helper::SCRIPTS = "$FindBin::Bin/helpers";

# Lyrion's loop, as the tests run it: timers fired as they fall due, in real time, until [cond] or [secs].
sub loopUntil {
	my ($cond, $secs) = @_;
	my $end = Time::HiRes::time() + ($secs || 10);
	while (!$cond->() && Time::HiRes::time() < $end) { select(undef, undef, undef, 0.05); Slim::Utils::Timers::run(0) }
	return $cond->();
}

subtest 'job and answer files' => sub {
	my $f = "$tmp/a.job";
	ok($HF->can('writeJob')->($f, { out => '/x/y', inc => ['/a', '/b'], kbps => 128, bad => "a\tb" }), 'written');
	ok(!-e "$f.tmp", 'no temporary file left');
	my $j = $HF->can('readJob')->($f);
	is_deeply($j, { out => '/x/y', inc => ['/a', '/b'], kbps => 128 }, 'read back; a value with a tab refused');
	$HF->can('writeResult')->("$tmp/o", { ok => 1, why => "two\nlines" });
	is_deeply($HF->can('readResult')->("$tmp/o"), { ok => 1, why => 'two lines' }, 'an answer is one line a key');
	is($HF->can('readResult')->("$tmp/none"), undef, 'no answer: undef');
};

subtest 'a job runs once and answers once' => sub {
	my $out = "$tmp/echo1";
	my @got;
	$H->can('run')->({ name => 'echo', key => 'k1', out => $out, job => { word => 'hello' }, done => sub { push @got, [@_] } });
	ok(loopUntil(sub { @got }), 'answered');
	is(scalar @got, 1, 'once');
	is($got[0][0], 1, 'ok');
	is($got[0][2]{word}, 'hello', 'the helper read its job');
	is($HF->can('readText')->($out), 'made from hello', 'its output is there, whole');
	ok(!-e "$out.result", 'its answer file cleared away');
	is($H->can('busy')->(), 0, 'nothing left running');
};

subtest 'asked twice for one key: one program, both told' => sub {
	my $out = "$tmp/echo2";
	my @got;
	$H->can('run')->({ name => 'echo', key => 'k2', out => $out, job => { word => 'a', wait => 0.5 }, done => sub { push @got, 'first' } });
	$H->can('run')->({ name => 'echo', key => 'k2', out => $out, job => { word => 'b' }, done => sub { push @got, 'second' } });
	ok(loopUntil(sub { @got == 2 }), 'both answered');
	is_deeply([sort @got], ['first', 'second'], 'each once');
	is($HF->can('readText')->("$out.runs"), "1\n", 'the helper ran once');
};

subtest 'a failing helper' => sub {
	my @got;
	$H->can('run')->({ name => 'fail', key => 'k3', out => "$tmp/f1", job => {}, done => sub { push @got, [@_] } });
	ok(loopUntil(sub { @got }), 'answered');
	is($got[0][0], 0, 'not ok');
	like($got[0][1], qr/ended 3/, 'its exit code when it said nothing');
	@got = ();
	$H->can('run')->({ name => 'fail', key => 'k4', out => "$tmp/f2", job => { say => 1 }, done => sub { push @got, [@_] } });
	ok(loopUntil(sub { @got }), 'answered');
	is($got[0][1], 'it broke on two lines', 'its own words when it said why');
};

subtest 'too long: stopped' => sub {
	my @got;
	$H->can('run')->({ name => 'slow', key => 'k5', out => "$tmp/s1", timeout => 1, job => {}, done => sub { push @got, [@_] } });
	ok(loopUntil(sub { @got }, 5), 'answered within its time');
	like($got[0][1], qr/longer than 1 s/, 'told why');
	is($H->can('busy')->(), 0, 'its key is free');
};

subtest 'cancelled: answered once, its late timer harmless' => sub {
	my (@a, @b);
	$H->can('run')->({ name => 'slow', key => 'k6', out => "$tmp/s2", job => {}, done => sub { push @a, [@_] } });
	ok($H->can('cancel')->('k6'), 'cancelled');
	is_deeply($a[0], [0, 'cancelled', {}], 'told at once');
	# a new job under the same key before the old one's timer comes round
	$H->can('run')->({ name => 'echo', key => 'k6', out => "$tmp/s3", job => { word => 'new', wait => 0.3 }, done => sub { push @b, [@_] } });
	ok(loopUntil(sub { @b }), 'the new job answered');
	is(scalar @a, 1, 'the cancelled one was never told twice');
	is($b[0][0], 1, 'the new one finished as itself');
	ok(!$H->can('cancel')->('k6'), 'nothing left to cancel');
};

subtest "a stale job's timer leaves the key's new job alone" => sub {
	my @got;
	$H->can('run')->({ name => 'echo', key => 'k8', out => "$tmp/e8", job => { word => 'live', wait => 0.3 }, done => sub { push @got, [@_] } });
	# what a timer from an earlier job under k8 would hold: a program that has ended
	my $ended = bless {}, 'Ended';
	{ no strict 'refs'; *{'Ended::alive'} = sub { 0 }; *{'Ended::exit_code'} = sub { 0 } }
	Plugins::MaterialSkin::Away::Helper::_poll({ key => 'k8', gen => 0, proc => $ended, out => "$tmp/e8", waiters => [], name => 'old', file => "$tmp/none" });
	is($H->can('busy')->(), 1, 'the live job still holds its key');
	ok(loopUntil(sub { @got }), 'and answers as itself');
	is($got[0][2]{word}, 'live', 'with its own answer');
};

subtest 'a program asked to stop gently, and one that will not' => sub {
	require Proc::Background;
	local $Plugins::MaterialSkin::Away::Helper::GRACE = 0.5;
	my $gentle = Proc::Background->new($^X, "$FindBin::Bin/helpers/slow.pl");
	my $stubborn = Proc::Background->new($^X, "$FindBin::Bin/helpers/stubborn.pl");
	select(undef, undef, undef, 0.3);   # its TERM handler set
	$H->can('end')->($gentle, 'TERM');
	$H->can('end')->($stubborn, 'TERM');
	ok(loopUntil(sub { !$gentle->alive }, 5), 'TERM ends a program that listens');
	ok($stubborn->alive, 'one that ignores it is still there at first');
	ok(loopUntil(sub { !$stubborn->alive }, 8), 'and is killed once its grace is over');
	ok(loopUntil(sub { !Slim::Utils::Timers::pending() }, 5), 'nothing left to reap: the reaping timer stops');
};

subtest 'where perl cannot run a script' => sub {
	local $Plugins::MaterialSkin::Away::Helper::PERL = 'C:\\Lyrion\\SqueezeSvr.exe';
	is($H->can('available')->(), 0, 'not available');
	my @got;
	$H->can('run')->({ name => 'echo', key => 'k7', out => "$tmp/e7", job => {}, done => sub { push @got, [@_] } });
	is($got[0][0], 0, 'told at once, nothing started');
};

done_testing;
