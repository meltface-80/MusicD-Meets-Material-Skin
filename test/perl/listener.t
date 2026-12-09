#!/usr/bin/perl
# The tailnet's one way into Lyrion (Listener.pm): Material's own paths let in, nothing else of Lyrion's (its settings,
# another skin, a track's file, a plugin's page), nothing written to walk elsewhere; a request let in only with this
# run's engine mark and from one of the owner's own devices; the engine's gate given the same prefixes.
use strict;
use warnings;
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;
use HTTP::Request;
use Slim::Utils::Log;
require Plugins::MaterialSkin::Away::Listener;
my $L = 'Plugins::MaterialSkin::Away::Listener';
my $ok = sub { $L->can('allowed')->(shift) };

ok($ok->($_), "let in: $_") for qw(/material/ /material /material/html/js/main.min.js /material/svg/play /material/customcss/user
	/musicd/api/ping /musicd/api/phone/hello /musicd/api/tailscale /jsonrpc.js /cometd /cometd/connect /music/1234/cover_300x300_f /music/current/cover.jpg
	/html/images/radio.png /plugins/Qobuz/html/images/icon.png /imageproxy/https%3A%2F%2Fexample.com%2Fa.jpg/image.jpg);
ok(!$ok->($_), "refused: $_") for qw(/ /settings/index.html /settings/server/basic.html /Default/ /EN/html/docs/cli-api.html
	/music/1234/download /music/1234/download.flac /plugins/Qobuz/settings/basic.html /plugins/Qobuz/html/images/../../settings.html
	/material/../settings/index.html /material//x /material/%2e%2e/settings /material/a%2Fb /stream.mp3 /status.html /anyurl?p0=x
	/jsonrpc.jsx /cometdx /mallard/api/status /api/status /api/ping /api/health relative/path), '';
# The app's away probe knocks on /musicd/api/ping through the tunnel (core Away.reached): the engine's own /probe asks
# /api/ping or /api/health, Mallard's server's, which this gate refuses, so it can't be the app's test of the way.

ok($L->can('tailnetRange')->($_), "tailnet: $_") for qw(100.64.0.1 100.127.255.254 ::ffff:100.100.1.2 fd7a:115c:a1e0::1);
ok(!$L->can('tailnetRange')->($_), "not the tailnet: $_") for qw(100.63.0.1 100.128.0.1 192.168.1.2 127.0.0.1 fd7a:115c:a1e1::1);
is($L->can('lastForwarded')->('6.6.6.6, 100.64.0.9'), '100.64.0.9', "the caller is X-Forwarded-For's last entry (the engine's own)");

# Each request as Lyrion reads it.
my ($mark, $own) = ('m4rk', { '100.64.0.9' => 1 });
{ no warnings 'once';
  *Plugins::MaterialSkin::Away::Tailscale::mark = sub { $mark };
  *Plugins::MaterialSkin::Away::Tailscale::ownIps = sub { $own } }
my $judge = sub {
	my ($path, %h) = @_;
	my $r = HTTP::Request->new(POST => "http://x$path", [%h], 'body');
	$L->can('_judge')->("conn", $r);
	return ($r->uri->path, $L->can('callerOf')->('conn'), $r);
};
my ($p, $who, $r) = $judge->('/jsonrpc.js', 'X-Mallard-Via' => 'm4rk', 'X-Forwarded-For' => '100.64.0.9');
is($p, '/jsonrpc.js', "Material's JSON-RPC from one of your own devices: let in");
is($who, '100.64.0.9', '…its caller known to the routes');
ok(!defined $r->header('X-Mallard-Via'), '…the mark not passed on');
($p, $who, $r) = $judge->('/jsonrpc.js', 'X-Mallard-Via' => 'other', 'X-Forwarded-For' => '100.64.0.9');
is($p, '/musicd/tailnet-refused', 'another mark: refused');
is($r->method, 'GET', '…its method and body dropped') and is($r->content, '', '…');
ok(!defined $who, '…no caller kept');
($p) = $judge->('/jsonrpc.js', 'X-Forwarded-For' => '100.64.0.9');
is($p, '/musicd/tailnet-refused', 'no mark (something else on this machine): refused');
($p) = $judge->('/jsonrpc.js', 'X-Mallard-Via' => 'm4rk', 'X-Forwarded-For' => '100.64.0.10');
is($p, '/musicd/tailnet-refused', "a tailnet device that isn't yours: refused");
($p) = $judge->('/settings/index.html', 'X-Mallard-Via' => 'm4rk', 'X-Forwarded-For' => '100.64.0.9');
is($p, '/musicd/tailnet-refused', "your own device, but Lyrion's settings: refused");
$own = undef;
($p) = $judge->('/material/', 'X-Mallard-Via' => 'm4rk', 'X-Forwarded-For' => '100.70.0.1');
is($p, '/material/', "the engine hasn't said your devices yet: Tailscale's ranges");
($p) = $judge->('/material/', 'X-Mallard-Via' => 'm4rk', 'X-Forwarded-For' => '192.168.1.5');
is($p, '/musicd/tailnet-refused', '…and nothing outside them');
$mark = undef;
($p) = $judge->('/material/', 'X-Mallard-Via' => '', 'X-Forwarded-For' => '100.70.0.1');
is($p, '/musicd/tailnet-refused', 'no engine running: nothing comes in');

# The engine's gate holds the same prefixes: each one leads somewhere allowed() lets in.
for my $pre (do { no warnings "once"; @Plugins::MaterialSkin::Away::Listener::PREFIXES }) {
	(my $x = $pre) =~ s/\*$//;
	my $sample = { '/material/' => '/material/', '/musicd/api/' => '/musicd/api/status', '/jsonrpc.js' => '/jsonrpc.js', '/cometd' => '/cometd',
		'/music/' => '/music/1/cover', '/html/images/' => '/html/images/a.png', '/plugins/' => '/plugins/X/html/images/a.png', '/imageproxy/' => '/imageproxy/x/image.jpg' }->{$x};
	ok($sample && $ok->($sample), "gate prefix $pre: allowed() lets its own in");
}

done_testing;
