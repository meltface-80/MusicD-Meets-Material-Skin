package Plugins::MaterialSkin::Away::ApiTailscale;

# AWAY FROM HOME'S SWITCH AND SIGN-IN (Mallard's ApiTailscale.pm), for the app's Settings → Away from home:
#   GET  /musicd/api/tailscale                status (and the sign-in link while one is needed)
#   POST /musicd/api/tailscale/login          a sign-in link
#   POST /musicd/api/tailscale/logout         signed out; started afresh, waiting to be signed in
#   POST /musicd/api/tailscale/enable {on}    switched on (the engine fetched and checked first: Engine.pm) or off
#   POST /musicd/api/tailscale/hostname {hostname}   Lyrion's name on the tailnet (the engine started again under it)

use strict;
use Plugins::MaterialSkin::Away::Tailscale;

my $T = 'Plugins::MaterialSkin::Away::Tailscale';

sub routes { ('tailscale' => sub { $_[1]->(200, Plugins::MaterialSkin::Away::Tailscale::status()) }) }
sub posts {
	('tailscale/login' => sub { Plugins::MaterialSkin::Away::Tailscale::login($_[1]) },
	 'tailscale/logout' => sub { Plugins::MaterialSkin::Away::Tailscale::logout($_[1]) },
	 'tailscale/enable' => \&_enable,
	 'tailscale/hostname' => \&_hostname)
}

sub _enable {
	my ($q, $done) = @_;
	my $on = $q->{on};
	return $done->(400, { error => 'on: true or false' }) unless ref $on && ref($on) =~ /Boolean/;   # a JSON true or false, nothing else
	Plugins::MaterialSkin::Away::Tailscale::setEnabled($on ? 1 : 0, $done);
}

# A DNS label: letters, digits and hyphens, 1–63, not starting with a hyphen.
sub okHostname { my $h = shift // ''; return !ref $h && $h =~ /^[A-Za-z0-9][A-Za-z0-9-]{0,62}$/ ? 1 : 0 }

sub _hostname {
	my ($q, $done) = @_;
	my $h = $q->{hostname} // ''; $h =~ s/^\s+|\s+$//g unless ref $h;
	return $done->(400, { error => 'A name of letters, digits and hyphens (63 at most)' }) unless okHostname($h);
	Plugins::MaterialSkin::Away::Tailscale::setHostname($h, $done);
}

1;
