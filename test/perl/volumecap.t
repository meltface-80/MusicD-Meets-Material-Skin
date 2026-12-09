#!/usr/bin/perl
# Ported from Mallard (meltface-80/MusicD-LMS-Remote lms-plugin/test) by tools/port/mallard-test.py.
# A player's maximum volume (item 267; VolumeCap.pm): held inside Lyrion's own Slim::Player::Client::volume, the one method
# every player's level goes through, so no level over it is ever sent to a player; the slider's top; a phone told.
use strict;
use warnings;
use FindBin;

use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More ();
sub ok { my ($label, $cond) = @_; Test::More::ok($cond, $label) }

# ---- stand-ins for the Lyrion parts it uses ------------------------------------------------------------------------
my (%plugin, %server, @asked, @told);
my %watch;   # Lyrion's setChange: a pref's watchers, called with ($pref, $new, $client) after a client pref is set
{ package StandIn::Prefs; sub new { my ($c, $h, $o) = @_; bless { h => $h, o => $o }, $c } sub get { $_[0]{h}{ $_[1] } }
  sub set { my ($s, $k, $v) = @_; $s->{h}{$k} = $v; $_->($k, $v, $s->{o}) for $s->{o} ? @{ $watch{$k} || [] } : () }
  sub setChange { my ($s, $f, @p) = @_; push @{ $watch{$_} }, $f for @p }
  sub client { my ($s, $c) = @_; StandIn::Prefs->new($s->{h}{ 'client:' . $c->id } ||= {}, $c) } }
{ package Slim::Utils::Prefs; sub preferences { my $ns = shift; StandIn::Prefs->new($ns eq 'server' ? \%server : \%plugin) } }
{ package Slim::Player::Client;   # Lyrion's own: holds to 100, keeps the level, answers it
  my %players;
  sub new { my ($c, $id) = @_; $players{$id} = bless { id => $id, sent => [] }, $c }
  sub id { $_[0]{id} }
  sub getClient { $players{ $_[0] } }
  sub volume { my ($c, $v) = @_; if (defined $v) { $v = 100 if $v > 100; Slim::Utils::Prefs::preferences('server')->client($c)->set('volume', $v) } Slim::Utils::Prefs::preferences('server')->client($c)->get('volume') } }
{ package StandIn::Squeezebox; our @ISA = ('Slim::Player::Client');   # a player class: SUPER first, then sends what it answers
  sub volume { my $c = shift; my $v = $c->SUPER::volume(@_); push @{ $c->{sent} }, $v if defined $_[0]; $v } }
{ package Slim::Control::Request; sub executeRequest { my ($c, $cmd) = @_; push @asked, [$c->id, @$cmd]; $c->volume($cmd->[2]) if $cmd->[0] eq 'mixer' && $cmd->[1] eq 'volume' } }
{ package Plugins::MaterialSkin::Away::Phones; sub isPhonePlayer { ($_[0] // '') =~ /^02:4d:/ ? 1 : 0 } sub limit { push @told, [@_] } }

require Plugins::MaterialSkin::Away::VolumeCap;
my $V = 'Plugins::MaterialSkin::Away::VolumeCap';

# ---- pure ------------------------------------------------------------------------------------------------------------
ok('the cap from what is kept: 60', $V->can('capOf')->(60) == 60 && $V->can('capOf')->('60') == 60);
ok('…none (100) for nothing, nonsense or over 100', $V->can('capOf')->(undef) == 100 && $V->can('capOf')->('loud') == 100 && $V->can('capOf')->(140) == 100);
ok('a level over the cap is the cap', $V->can('cap')->(80, 60) == 60 && $V->can('cap')->(60, 60) == 60 && $V->can('cap')->(40, 60) == 40);
ok('…a muted level (negative) keeps its sign, its size held', $V->can('cap')->(-80, 60) == -60 && $V->can('cap')->(-40, 60) == -40);
ok('…no cap: untouched', $V->can('cap')->(95, 100) == 95);
my $s = $V->can('scale')->({ value => 75, min => 0, max => 100, step => 1, soft_limit => 100, type => 'number' }, 60);
ok('the slider runs 0 to the cap (max and soft_limit), its value under it', $s->{max} == 60 && $s->{soft_limit} == 60 && $s->{value} == 60 && $s->{min} == 0);
ok('…no cap or no volume: as it was', $V->can('scale')->({ max => 100 }, 100)->{max} == 100 && !defined $V->can('scale')->(undef, 60));

# ---- inside Lyrion ---------------------------------------------------------------------------------------------------
$V->can('init')->();
my $box = StandIn::Squeezebox->new('00:04:20:aa:bb:cc');
$box->volume(90);
ok('no cap kept: Lyrion sets 90', $box->{sent}[-1] == 90);
$V->can('set')->('00:04:20:aa:bb:cc', 60);
ok('a cap of 60 set while at 90: brought down to 60 at once, the screens told (mixer volume 60)', $box->{sent}[-1] == 60 && grep { $_->[1] eq 'mixer' && $_->[3] == 60 } @asked);
$box->volume(85);
ok('any later ask for 85 (Material, Lyrion\'s page, an IR remote…): the player is sent 60', $box->{sent}[-1] == 60);
ok('…and never anything over 60, at any step', !grep { $_ > 60 } @{ $box->{sent} }[1 .. $#{ $box->{sent} }]);
$box->volume(45);
ok('under the cap: as asked', $box->{sent}[-1] == 45);
ok('the cap is kept per player, lower-cased', $plugin{maxVolumes}{'00:04:20:aa:bb:cc'} == 60);
ok('another player: no cap', $V->can('of')->('00:04:20:11:22:33') == 100);
Slim::Utils::Prefs::preferences('server')->client($box)->set('volume', 90);   # Lyrion's mixer while the level is held at 0
ok('the volume pref written past the cap without volume() (Lyrion\'s temporary-silence path): put back to 60', Slim::Utils::Prefs::preferences('server')->client($box)->get('volume') == 60);
Slim::Utils::Prefs::preferences('server')->client($box)->set('volume', 30);
ok('…under it: left as written', Slim::Utils::Prefs::preferences('server')->client($box)->get('volume') == 30);
$V->can('set')->('00:04:20:aa:bb:cc', 100);
$box->volume(85);
ok('cap taken off (100): 85 again', $box->{sent}[-1] == 85 && !exists $plugin{maxVolumes}{'00:04:20:aa:bb:cc'});
$V->can('set')->('02:4d:01:02:03:04', 50);
ok('a phone\'s cap is told to the phone', @told && $told[-1][0] eq '02:4d:01:02:03:04' && $told[-1][1] == 50);

# Where this repository uses it: Away.pm wraps Lyrion's volume at start, the app's settings route sets it, the phone's
# channel says it. (Mallard's zone-state slider has no counterpart here: Material reads the level from Lyrion, held.)
my $read = sub { local $/; open(my $fh, '<', "$FindBin::Bin/../../MaterialSkin/$_[0]") or die "$_[0]: $!"; <$fh> };
ok('Away.pm wraps Lyrion\'s volume at start', $read->('Away.pm') =~ /VolumeCap::init\(\$log\)/);
my $ap = $read->('Away/ApiAway.pm');
ok('GET and POST …/players/<id>/max-volume, set through VolumeCap', $ap =~ m{qr\{\^players/\(\[\^/\]\+\)/max-volume\$\}} && $ap =~ /VolumeCap::set\(\$id, \$n\)/);
my $ph = $read->('Away/Phones.pm');
ok('a phone\'s channel says its cap as it opens', $ph =~ /_tell\(\$p, \{ cmd => 'limit', max => 0 \+ Plugins::MaterialSkin::Away::VolumeCap::of\(\$id\) \}\)/);
ok('…another device\'s volume for a phone is held to it', $ph =~ /PhoneLevel::command\(\$q, \$p->\{level\}, Plugins::MaterialSkin::Away::VolumeCap::of\(\$id\)\)/);

Test::More::done_testing();
