#!/usr/bin/perl
# The app's routes (Api.pm): found by method and path, a body read as JSON (a broken one: {}), ONE answer however a route
# calls back, a route that dies answered 500 and logged, a path with an id in it decoded; the settings routes' checks
# (ApiAway.pm max volume, ApiTailscale.pm enable and hostname).
use strict;
use warnings;
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;
use HTTP::Request;
use HTTP::Response;
use JSON::XS ();
use Slim::Utils::Log;
use Slim::Utils::Timers;
use Slim::Utils::Prefs;

my @sent;
{ no warnings 'once';
  *Slim::Web::HTTP::addHTTPResponse = sub { my ($c, $r, $body) = @_; push @sent, { code => $r->code, body => $$body, type => scalar $r->content_type } };
  *Slim::Web::Pages::addRawFunction = sub {};
  *Slim::Player::Client::getClient = sub { ($_[0] // '') =~ /^00:04:20:/ ? bless({ id => $_[0] }, 'Box') : undef };
  *Box::id = sub { $_[0]{id} };
}
require Plugins::MaterialSkin::Away::Api;
my $A = 'Plugins::MaterialSkin::Away::Api';
$A->can('init')->(Slim::Utils::Log::logger('plugin.musicd-away'));
my $conn = bless {}, 'Conn';
{ no warnings 'once'; *Conn::connected = sub { 1 } }

sub call {
	my ($method, $path, $body) = @_;
	@sent = ();
	my $req = HTTP::Request->new($method => "http://lyrion$path", [], defined $body ? $body : ());
	my $res = HTTP::Response->new(200); $res->request($req);
	$A->can('handle')->($conn, $res);
	my $s = $sent[0] or return (undef, undef, scalar @sent);
	return ($s->{code}, eval { JSON::XS::decode_json($s->{body}) }, scalar @sent);
}

my ($code, $json, $n) = call(GET => '/musicd/api/ping');
is($code, 200, 'ping') and ok($json->{ok}, '…ok');
($code, $json) = call(GET => '/musicd/api/status/');
is($json->{app}, 'musicd-material', 'status: the app it serves (a trailing slash is the same route)');
ok(!$json->{away}, '…at home');
($code) = call(GET => '/musicd/api/nothing');
is($code, 404, 'no such route: 404');
($code) = call(DELETE => '/musicd/api/ping');
is($code, 404, 'another method: 404');

# One answer, a route that dies, a body that isn't JSON.
{ no warnings 'redefine';
  my $t = $A->can('table')->();
  $t->{GET}{twice} = sub { $_[1]->(200, { n => 1 }); $_[1]->(200, { n => 2 }) };
  $t->{GET}{dies} = sub { die "broken\n" };
  $t->{POST}{echo} = sub { $_[1]->(200, { got => $_[0] }) };
}
($code, $json, $n) = call(GET => '/musicd/api/twice');
is($n, 1, 'a route that answers twice: one answer sent') and is($json->{n}, 1, '…the first');
@Slim::Utils::Log::LINES = ();
($code, $json, $n) = call(GET => '/musicd/api/dies');
is($code, 500, 'a route that dies: 500');
ok((grep { $_->[0] eq 'error' && $_->[1] =~ /broken/ } @Slim::Utils::Log::LINES), '…and logged');
($code, $json) = call(POST => '/musicd/api/echo', '{"a":1}');
is_deeply($json->{got}, { a => 1 }, 'a JSON body read');
($code, $json) = call(POST => '/musicd/api/echo', 'not json');
is_deeply($json->{got}, {}, 'a broken body: {}');
($code, $json) = call(POST => '/musicd/api/echo', '[1,2]');
is_deeply($json->{got}, {}, 'a body that is not an object: {}');

# A player's maximum volume.
($code, $json) = call(GET => '/musicd/api/players/00%3A04%3A20%3Aaa%3Abb%3Acc/max-volume');
is($code, 200, 'max volume: the id decoded from the path') and is($json->{max_volume}, 100, '…none yet: 100');
($code, $json) = call(POST => '/musicd/api/players/00:04:20:aa:bb:cc/max-volume', '{"max_volume":60}');
is($json->{max_volume}, 60, 'set to 60');
is(Slim::Utils::Prefs::preferences('plugin.musicd-away')->get('maxVolumes')->{'00:04:20:aa:bb:cc'}, 60, "…kept in the plugin's prefs");
($code) = call(POST => '/musicd/api/players/00:04:20:aa:bb:cc/max-volume', '{"max_volume":101}');
is($code, 400, 'over 100: refused');
($code) = call(POST => '/musicd/api/players/00:04:20:aa:bb:cc/max-volume', '{"max_volume":"x"}');
is($code, 400, 'not a number: refused');
($code) = call(POST => '/musicd/api/players/00:04:20:aa:bb:cc/max-volume', '{"max_volume":[60]}');
is($code, 400, 'a list: refused');
($code) = call(GET => '/musicd/api/players/11:22:33:44:55:66/max-volume');
is($code, 404, 'a player Lyrion has not: 404');

# Away from home's switch and name: what the engine would be given is checked first.
($code) = call(POST => '/musicd/api/tailscale/enable', '{"on":"yes"}');
is($code, 400, 'enable: only a JSON true or false');
($code) = call(POST => '/musicd/api/tailscale/hostname', '{"hostname":"-bad"}');
is($code, 400, 'hostname: not a DNS label, refused');
($code) = call(POST => '/musicd/api/tailscale/hostname', '{"hostname":"a b"}');
is($code, 400, '…nor with a space');
($code, $json) = call(POST => '/musicd/api/tailscale/hostname', '{"hostname":" lyrion-den "}');
is($code, 200, 'a good name: kept') and is($json->{hostname}, 'lyrion-den', '…trimmed');

done_testing;
