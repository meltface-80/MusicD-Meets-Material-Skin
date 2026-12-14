package Plugins::MaterialSkin::Away::PhonePlay;

# PLAY OR PAUSE, NEVER LOST IN A NETWORK CHANGE (owner, 14 Dec: "playing on WiFi, paused, turned off WiFi, pressed play,
# no audio, paused and pressed play now audio play is heard"). Lyrion's Play on the paused phone is a "resume" on the
# phone's channel (ResumeInPlace.pm). Wi-Fi turned off leaves that channel's connection OPEN on Lyrion's side (nothing
# closes it, and its pings go into the void for minutes), while the phone's new one, over Tailscale, opens a few seconds
# later: a "resume" sent meanwhile went only down the dead one, and the phone never played. So the last pause or resume
# is kept, and a channel that opens is sent it again when the phone hasn't been heard from since (it acts on one at once:
# its playing changes and it reports, Phones::report), within REPLAY_S. A stop or a fresh track supersedes it (it carries
# its own playing). The phone's pause and resume are its player's pause and play: a second one changes nothing.
#   note($p, $ev, $now)    the phone [p] was sent [ev]: kept when it is a pause or a resume, forgotten on a stop or fresh add
#   heard($p, $now)        the phone reported
#   due($p, $now)          the kept pause or resume to send a channel opening now, or undef
#   recent($p, $now)       whether the phone was heard from (or its channel was open) in the last RECENT_S

use strict;

use constant REPLAY_S => 120;
use constant RECENT_S => 60;

sub note {
	my ($p, $ev, $now) = @_;
	my $cmd = ref $ev eq 'HASH' ? ($ev->{cmd} // '') : '';
	if ($cmd eq 'pause' || $cmd eq 'resume') { $p->{play} = { ev => { cmd => $cmd }, at => $now } }
	elsif ($cmd eq 'stop' || ($cmd eq 'add' && _true($ev->{fresh}))) { delete $p->{play} }
}

sub _true { my $v = shift; return ref $v eq 'SCALAR' ? (${$v} ? 1 : 0) : ($v ? 1 : 0) }   # \1 and \0 as the relay sends them

sub heard { my ($p, $now) = @_; $p->{heard} = $now }

sub due {
	my ($p, $now) = @_;
	my $k = $p->{play} or return undef;
	return undef if $now - $k->{at} > REPLAY_S;
	return undef if defined $p->{heard} && $p->{heard} >= $k->{at};
	return $k->{ev};
}

sub recent { my ($p, $now) = @_; return defined $p->{seen} && $now - $p->{seen} <= RECENT_S ? 1 : 0 }

1;
