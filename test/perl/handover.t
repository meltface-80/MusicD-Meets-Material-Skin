#!/usr/bin/perl
# The queue goes with the phone (Handover.pm): the window copied (100 before, 400 after), the last zone that played
# (a phone's own player at home, never away) and the last room (never a phone's), the phone one zone home and away
# (played last at home, its queue stays its own), a copy that loads without playing at the same track and keeps the place for Play, and the take and
# give guards (the phone playing, the zone playing: 409, stop_home). Run on stand-in players that note each command.
use strict;
use warnings;
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;
use Slim::Utils::Prefs;

# A player: a queue of urls, the current index, a play mode; every execute noted (status answered from the queue).
package Fake {
	sub new { my ($c, %o) = @_; bless { queue => [], cur => 0, mode => 'stop', power => 1, time => 0, repeat => 0, said => [], %o }, $c }
	sub id { $_[0]{id} }
	sub name { $_[0]{name} // $_[0]{id} }
	sub power { $_[0]{power} }
	sub master { $_[0] }
	sub execute {
		my ($self, $cmd) = @_;
		push @{ $self->{said} }, [@$cmd];
		my $q = $self->{queue};
		if ($cmd->[0] eq 'status' && $cmd->[1] eq '-') {
			return Res->new({ playlist_tracks => scalar @$q, playlist_cur_index => $self->{cur}, time => $self->{time},
				'playlist repeat' => $self->{repeat} });
		}
		if ($cmd->[0] eq 'status') {
			my ($from, $n) = @$cmd[1, 2];
			my @rows = map { { url => $_ } } grep { defined } @$q[$from .. $from + $n - 1];
			return Res->new({ playlist_loop => \@rows });
		}
		$self->{queue} = [] if ($cmd->[1] // '') eq 'clear';
		$self->{queue} = [ @{ $cmd->[3] } ] if $cmd->[1] && $cmd->[1] eq 'addtracks';
		$self->{cur} = $cmd->[2] if $cmd->[1] && $cmd->[1] eq 'jump';
		$self->{mode} = 'stop' if $cmd->[0] eq 'stop';
		return Res->new({});
	}
	sub did { my ($self, $s) = @_; scalar grep { join(' ', map { $_ // 'undef' } @$_) eq $s } @{ $self->{said} } }
}
package Res { sub new { bless { r => $_[1] }, $_[0] } sub getResult { $_[0]{r}{ $_[1] } } }
package main;

my (%players, %away);
{ no warnings 'once';
	*Plugins::MaterialSkin::Away::Phones::isPhonePlayer = sub { ($_[0] // '') =~ /^02:4d:/i ? 1 : 0 };
	*Slim::Player::Client::getClient = sub { $players{ $_[0] // '' } };
	*Slim::Player::Client::clients = sub { values %players };
	*Slim::Player::Source::playmode = sub { $_[0]{mode} };
}
require Plugins::MaterialSkin::Away::Handover;
{ no warnings qw(once redefine); *Plugins::MaterialSkin::Away::Phones::away = sub { $away{ $_[0] // '' } ? 1 : 0 } }   # after Phones.pm's own
my $H = 'Plugins::MaterialSkin::Away::Handover';

# The window.
is_deeply([ $H->can('window')->(0, 10) ], [0, 10, 0], 'a short queue goes whole');
is_deeply([ $H->can('window')->(250, 1000) ], [150, 501, 100], '100 before the current track and 400 after');
is_deeply([ $H->can('window')->(999, 1000) ], [899, 101, 100], 'at the end: what is there');
is_deeply([ $H->can('window')->(undef, 5) ], [0, 5, 0], 'no current track: from the top');

# The last zone that played.
my $PHONE = '02:4d:e4:fd:f8:c2';
my $ZONE  = 'd8:9e:f3:87:a0:ad';
my $DEN   = 'd8:9e:f3:87:a0:ae';
my $prefs = preferences('plugin.musicd-away');
$prefs->set('lastZone', $ZONE);
is($H->can('lastRoom')->(), $ZONE, 'the last zone kept before 1.1.13 is the last room');
$prefs->set('lastZone', '');
$away{$PHONE} = 1;
$H->can('played')->($PHONE);
is($H->can('lastZone')->(), '', 'a phone playing away is no zone');
$H->can('played')->($ZONE);
$away{$PHONE} = 0;
$H->can('played')->($PHONE);
is($H->can('lastZone')->(), $PHONE, 'the phone playing at home is the last zone');
is($H->can('lastRoom')->(), $ZONE, '…the last room is the last that played but a phone');
$H->can('played')->($ZONE);
is($H->can('lastZone')->(), $ZONE, 'the last zone that played is kept');

# Taking the queue when leaving home.
sub fresh {
	%players = ();
	$players{$PHONE} = Fake->new(id => $PHONE, name => 'Phone');
	$players{$ZONE}  = Fake->new(id => $ZONE, name => 'Kitchen', mode => 'play', cur => 2, time => 61.5, repeat => 2,
		queue => [ map { "file:///m/$_.flac" } 1 .. 5 ]);
	$players{$DEN}   = Fake->new(id => $DEN, name => 'Den');
}
sub call { my ($name, $q) = @_; my @r; $H->can($name)->($q, sub { @r = @_ }); @r }

fresh();
my ($code, $res) = call('_take', { player_id => $PHONE });
is($code, 200, 'take: answered');
ok($res->{ok}, '…the queue taken');
is_deeply([ @$res{qw(count start room name)} ], [5, 2, $ZONE, 'Kitchen'], '…its count, place and zone said');
my $p = $players{$PHONE};
is_deeply($p->{queue}, $players{$ZONE}{queue}, 'the phone has the zone\'s queue');
is($p->{cur}, 2, '…at the same track');
ok($p->did('stop') && $p->did('playlist jump 2 undef 1'), '…loaded stopped, not playing (noplay)');
ok($p->did('playlist repeat 2') && $p->did('playlist shuffle 0'), '…its repeat kept, not shuffled again');
my @order = map { $_->[0] eq 'stop' ? 'stop' : $_->[1] // '' } @{ $p->{said} };
ok((grep { $order[$_] eq 'stop' } 0 .. $#order)[0] < (grep { $order[$_] eq 'jump' } 0 .. $#order)[0], '…stopped before the jump');
is($players{$ZONE}{mode}, 'play', 'the zone plays on (stop_home off)');
is($H->can('seekDue')->($PHONE, 'file:///m/2.flac'), undef, 'the place is for that track only…');
call('_take', { player_id => $PHONE });
is($H->can('seekDue')->($PHONE, 'file:///m/3.flac'), 61.5, '…and Play goes on from it');
is($H->can('seekDue')->($PHONE, 'file:///m/3.flac'), undef, '…once');

fresh();
($code, $res) = call('_take', { player_id => $PHONE, stop_home => 1 });
ok($res->{ok} && $players{$ZONE}->did('stop') && $players{$ZONE}->did('playlist clear'), 'stop_home: the zone stopped and cleared');
fresh();
($code, $res) = call('_take', { player_id => $PHONE, stop_home => 'false' });
ok(!$players{$ZONE}->did('stop'), 'stop_home "false": left alone');

fresh();
$players{$PHONE}{mode} = 'play';
($code, $res) = call('_take', { player_id => $PHONE });
ok($res->{none} && !@{ $players{$PHONE}{queue} }, 'the phone playing: its own music is left alone');
($code) = call('_take', { player_id => '02:4d:00:00:00:01' });
is($code, 404, 'a phone that isn\'t with Lyrion: 404 (the app tries again)');
fresh();
$players{$ZONE}{queue} = [];
($code, $res) = call('_take', { player_id => $PHONE });
ok($res->{none}, 'an empty zone: nothing taken');

# One zone, home and away: the phone played last at home, paused, and left; its own queue goes on with it.
fresh();
$players{$PHONE}{queue} = [ 'file:///m/a.flac', 'file:///m/b.flac' ];
$players{$PHONE}{mode} = 'pause';
$H->can('played')->($ZONE);
$H->can('played')->($PHONE);
($code, $res) = call('_take', { player_id => $PHONE });
ok($res->{none} && $res->{why} =~ /own queue/, 'the phone played last at home: nothing taken');
is_deeply($players{$PHONE}{queue}, [ 'file:///m/a.flac', 'file:///m/b.flac' ], '…its own queue left as it was');
ok(!$players{$PHONE}->did('stop') && !$players{$PHONE}->did('playlist clear'), '…not stopped, not cleared (Play goes on)');
my $other = '02:4d:00:00:00:02';
$players{$other} = Fake->new(id => $other, name => 'Other phone');
($code, $res) = call('_take', { player_id => $other });
ok($res->{ok} && $res->{room} eq $ZONE, 'another phone leaving takes the last room, never a phone\'s queue');
$H->can('played')->($ZONE);

# Giving it back at home.
fresh();
$players{$PHONE}{queue} = [ 'file:///m/a.flac', 'file:///m/b.flac' ];
$players{$PHONE}{cur} = 1;
($code, $res) = call('_give', { player_id => $PHONE });
is($code, 409, 'give to the last zone while it plays: 409');
ok($res->{playing} && $res->{name} eq 'Kitchen' && @{ $players{$ZONE}{queue} } == 5, '…its queue left alone');
($code, $res) = call('_give', { player_id => $PHONE, home_zone => $DEN });
ok($res->{ok} && $res->{name} eq 'Den', 'give to the chosen zone');
is_deeply($players{$DEN}{queue}, $players{$PHONE}{queue}, '…the phone\'s queue on it');
is($players{$DEN}{cur}, 1, '…at the same track, not playing');
$players{$ZONE}{mode} = 'stop';
($code, $res) = call('_give', { player_id => $PHONE, home_zone => $PHONE });
ok($res->{ok} && $res->{room} eq $ZONE, 'a phone is never a home zone: the last zone instead');
$H->can('played')->($PHONE);
$players{$ZONE}{queue} = [];
($code, $res) = call('_give', { player_id => $PHONE });
ok($res->{ok} && $res->{room} eq $ZONE, 'the phone played last at home: its queue comes home to the last room');

# The zones for Settings.
($code, $res) = call('_zones', {});
is_deeply([ map { $_->{name} } @{ $res->{zones} } ], ['Den', 'Kitchen'], 'zones: the players but phones, by name');
is($res->{last}, $ZONE, '…and the last room that played (the phone played after it)');

done_testing();
