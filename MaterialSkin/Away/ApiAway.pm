package Plugins::MaterialSkin::Away::ApiAway;

# THE APP'S OWN SERVER SETTINGS (Mallard's ApiPlayers.pm max-volume half), for the app's native Settings pages:
#   GET  /musicd/api/players/<id>/max-volume   { player_id, max_volume } (100: none)
#   POST /musicd/api/players/<id>/max-volume {max_volume}   a player's ceiling (VolumeCap.pm), applied at once
#   GET  /musicd/api/away                      what away-from-home playback can do here: { opus, helpers, phones }

use strict;
use Plugins::MaterialSkin::Away::Helper;
use Plugins::MaterialSkin::Away::Opus;
use Plugins::MaterialSkin::Away::Phones;
use Plugins::MaterialSkin::Away::VolumeCap;

my $ID = qr/^[0-9a-f]{2}(?::[0-9a-f]{2}){5}$/i;

sub routes { ('away' => \&_away) }
sub patterns {
	(['GET', qr{^players/([^/]+)/max-volume$}, \&_getMax],
	 ['POST', qr{^players/([^/]+)/max-volume$}, \&_setMax])
}

sub _away {
	my ($q, $done) = @_;
	$done->(200, { helpers => Plugins::MaterialSkin::Away::Helper::available() ? \1 : \0,
		opus => Plugins::MaterialSkin::Away::Opus::available() ? \1 : \0,
		phones => 0 + @{ Plugins::MaterialSkin::Away::Phones::list() } });
}

sub _player { my $id = shift // ''; return $id =~ $ID && Slim::Player::Client::getClient($id) ? lc $id : undef }

sub _getMax {
	my ($q, $done, $id) = @_;
	$id = _player($id) or return $done->(404, { error => 'No such player' });
	$done->(200, { player_id => $id, max_volume => 0 + Plugins::MaterialSkin::Away::VolumeCap::of($id) });
}

sub _setMax {
	my ($q, $done, $id) = @_;
	$id = _player($id) or return $done->(404, { error => 'No such player' });
	my $n = $q->{max_volume};
	return $done->(400, { error => 'max_volume: 0 to 100' }) unless defined $n && !ref $n && "$n" =~ /^\s*\d+(?:\.\d+)?\s*$/ && $n <= 100;
	$done->(200, { player_id => $id, max_volume => 0 + Plugins::MaterialSkin::Away::VolumeCap::set($id, $n) });
}

1;
