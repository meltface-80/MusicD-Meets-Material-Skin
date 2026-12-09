#!/usr/bin/perl
# The Tailscale engine's supervisor (Tailscale.pm): ONE status chain however often the engine is started again (Mallard's
# item 230: an old engine's late /status answer began a second chain), switched off and on while the engine is being
# made ready still starts it (the newest wish wins), one start timer however often asked, and the engine stopped with
# TERM through Helper::end (never Proc::Background's die, which sleeps on Lyrion's thread).
use strict;
use warnings;
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;
use File::Temp qw(tempdir);
use Slim::Utils::Timers;
use Slim::Utils::Prefs;

my $D = tempdir(CLEANUP => 1);
my (@calls, @ended, @ensure);
BEGIN { $INC{'Proc/Background.pm'} = 1 }
{ package Proc::Background; sub new { bless { alive => 1 }, shift } sub alive { $_[0]{alive} } sub exit_code { 0 } sub pid { 0 }
  sub die { Test::More::fail("Proc::Background's die: it sleeps on Lyrion's thread") } }
require Plugins::MaterialSkin::Away::Tailscale;
my $T = 'Plugins::MaterialSkin::Away::Tailscale';
{ no warnings "once"; $Plugins::MaterialSkin::Away::Engine::DIR = $D }
{ no warnings qw(redefine once);
	*Plugins::MaterialSkin::Away::Engine::ensure = sub { push @ensure, shift };   # answered by the test (the helper's work)
	*Plugins::MaterialSkin::Away::Helper::end = sub { my ($p, $sig) = @_; push @ended, $sig; $p->{alive} = 0 };
	*Plugins::MaterialSkin::Away::Tailscale::_call = sub { my ($m, $pq, undef, undef, $cb) = @_; push @calls, { m => $m, pq => $pq, cb => $cb } };
}
Slim::Utils::Prefs::preferences('plugin.musicd-away')->set('tsEnabled', 1);
my $cf = "$D/control";

sub fire { Slim::Utils::Timers::run(1000) }   # every timer due within the next while
sub ready { my $cb = shift @ensure or return 0; $cb->('/bin/engine'); 1 }
sub port { open(my $fh, '>', $cf) or die $!; print $fh "4567\n"; close $fh; Slim::Utils::Timers::run(0.3) }
sub answer { my $pq = shift; my ($c) = grep { $_->{pq} eq $pq } @calls or return 0; @calls = grep { $_ != $c } @calls; $c->{cb}->(@_); 1 }
sub statusAsks { 0 + grep { $_->{pq} eq '/status' } @calls }

subtest 'one status chain across a restart' => sub {
	$T->can('start')->();
	ok(ready(), 'the engine made ready');
	port();
	ok(answer('/start', {}), 'started: /start asked');
	is(statusAsks(), 1, '…then its status');
	$T->can('restart')->();
	is_deeply(\@ended, ['TERM'], 'the old engine stopped with TERM');
	Slim::Utils::Timers::run(0.5);   # start() again
	ok(ready(), 'a new engine');
	port();
	answer('/start', {});
	is(statusAsks(), 2, 'the new engine asked its status (the old answer still on the way)');
	answer('/status', { state => 'Running', serving => 1 }) for 1 .. 2;
	is(0 + grep({ $_->[2] == \&Plugins::MaterialSkin::Away::Tailscale::_poll } @Slim::Utils::Timers::T), 1, 'one poll waiting, never two');
	Slim::Utils::Timers::run(6);
	is(statusAsks(), 1, 'one status asked each round');
};

subtest 'switched off and on while the engine is made ready' => sub {
	$T->can('stop')->();
	@calls = (); @ensure = (); unlink $cf; Slim::Utils::Timers::clear();
	$T->can('setEnabled')->(1, sub {});
	is(scalar @ensure, 1, 'making the engine ready');
	$T->can('setEnabled')->(0, sub {});
	$T->can('setEnabled')->(1, sub {});
	is(scalar @ensure, 1, 'no second start while the first is pending');
	ready();
	port();
	ok(answer('/start', {}), 'on is the newest wish: the engine started');
	$T->can('setEnabled')->(0, sub {});
	is($T->can('status')->()->{state}, 'Stopped', 'and off stops it');
};

subtest 'switched off while being made ready' => sub {
	@calls = (); @ensure = (); unlink $cf; Slim::Utils::Timers::clear();
	$T->can('setEnabled')->(1, sub {});
	$T->can('setEnabled')->(0, sub {});
	ready();
	port();
	is(scalar @calls, 0, 'off is the newest wish: nothing started');
};

subtest 'one start timer however often asked' => sub {
	Slim::Utils::Timers::clear();
	$T->can('restart')->() for 1 .. 3;
	is(0 + grep({ $_->[2] == \&Plugins::MaterialSkin::Away::Tailscale::start } @Slim::Utils::Timers::T), 1, 'one');
};

done_testing;
