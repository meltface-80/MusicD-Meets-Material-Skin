package Plugins::MaterialSkin::Away::Api;

# THE APP'S OWN ROUTES, SERVED BY LYRION (Mallard's Api.pm, its router): /musicd/api/… answered by the plugin as JSON
# (or a held-open channel, or a file by Lyrion's own sender). Every route is a handler (q, done[, captures…]) that calls
# done(code, data[, headers]) once — at once or later, never blocking: what takes time is a helper's (Helper.pm).
#   GET  /musicd/api/status     { app, version, tailscale, away, phones }: how the app finds Lyrion, at home or away
#   the phone as a player: ApiPhone.pm; away from home's switch: ApiTailscale.pm; the app's server settings: ApiAway.pm

use strict;
use JSON::XS ();
use Plugins::MaterialSkin::Away::ApiAway;
use Plugins::MaterialSkin::Away::ApiPhone;
use Plugins::MaterialSkin::Away::ApiTailscale;
use Plugins::MaterialSkin::Away::Handover;
use Plugins::MaterialSkin::Away::Listener;
use Plugins::MaterialSkin::Away::Tailscale;

my $log;
my $JSON = JSON::XS->new->utf8->canonical;
our $REQUEST;   # the request being answered (its headers), while its handler runs
our $VIA;       # the tailnet address it came from (Listener.pm), undef at home
my (%GET, %POST, @PATTERNS);

sub init {
	$log = shift;
	table();
	Slim::Web::Pages->addRawFunction(qr{^/musicd/api/}, \&handle);   # matched against the whole path (Tie::RegexpHash)
}

# The routes (a test reads them without Lyrion).
sub table {
	%GET = ('status' => \&_status, 'ping' => sub { $_[1]->(200, { ok => \1 }) },
		Plugins::MaterialSkin::Away::ApiPhone::routes(), Plugins::MaterialSkin::Away::ApiTailscale::routes(), Plugins::MaterialSkin::Away::ApiAway::routes(),
		Plugins::MaterialSkin::Away::Handover::routes());
	%POST = (Plugins::MaterialSkin::Away::ApiPhone::posts(), Plugins::MaterialSkin::Away::ApiTailscale::posts(), Plugins::MaterialSkin::Away::Handover::posts());
	@PATTERNS = (Plugins::MaterialSkin::Away::ApiAway::patterns());   # [method, path regex, handler(q, done, captures…)]
	return { GET => \%GET, POST => \%POST, PATTERNS => \@PATTERNS };
}

# [data] as JSON; a held-open channel ({__raw}); a file from disk ({__file}, Lyrion's sender: Range included). [headers]
# replace the defaults.
sub _send {
	my ($client, $response, $code, $data, $headers) = @_;
	return unless $client->connected;
	return $data->{__raw}->($client, $response) if ref $data eq 'HASH' && $data->{__raw};
	if (ref $data eq 'HASH' && $data->{__file}) {
		$response->code($code);
		$response->header('Cache-Control' => 'no-store, no-transform');
		$response->header($_ => $headers->{$_}) for sort keys %{ $headers || {} };
		return Slim::Web::HTTP::sendStreamingFile($client, $response, $data->{type} || 'application/octet-stream', $data->{__file}, undef, 1);
	}
	$response->code($code);
	$response->content_type('application/json; charset=utf-8');
	$response->header('Cache-Control' => 'no-store');
	$response->header('Connection' => 'close');
	$response->header($_ => $headers->{$_}) for sort keys %{ $headers || {} };
	my $body = $JSON->encode(defined $data ? $data : {});
	reply($client, $response, \$body);
}

# Written as Lyrion writes its own pages: queued, and sent as the socket takes it. NEVER HTTP::Daemon's send_response:
# Lyrion's sockets are non-blocking, so one write meeting a full send buffer would stop part-way (Mallard's lesson).
sub reply {
	my ($client, $response, $bodyRef) = @_;
	$response->header('Content-Length' => length $$bodyRef);
	$response->content('');
	Slim::Web::HTTP::addHTTPResponse($client, $response, $bodyRef, 1, 0);
}

# The query: a repeated key is a list.
sub query {
	my $uri = shift;
	my %q;
	my @pairs = $uri->query_form;
	while (my ($k, $v) = splice @pairs, 0, 2) {
		utf8::decode($v) unless utf8::is_utf8($v);
		if (exists $q{$k}) { $q{$k} = [ ref $q{$k} ? @{ $q{$k} } : $q{$k}, $v ] } else { $q{$k} = $v }
	}
	return \%q;
}

# The handler for [method] [path] (below /musicd/api/), its captures bound: undef when there is none.
sub route {
	my ($method, $path) = @_;
	my $table = $method eq 'GET' ? \%GET : $method eq 'POST' ? \%POST : {};
	return $table->{$path} if $table->{$path};
	for my $p (@PATTERNS) {
		next unless $p->[0] eq $method && (my @cap = $path =~ $p->[1]);
		my $h = $p->[2];
		return sub { $h->(@_, map { my $c = $_; $c =~ s/%([0-9A-Fa-f]{2})/chr(hex($1))/ge; $c } @cap) };
	}
	return undef;
}

sub handle {
	my ($client, $response) = @_;
	my $req = $response->request;
	my ($path) = $req->uri->path =~ m{^/musicd/api/(.*?)/?$};
	my $fn = route($req->method, $path // '') or return _send($client, $response, 404, { error => 'No such route' });
	my $q = query($req->uri);
	if ($req->method eq 'POST') {   # the body as JSON (an empty or broken one: {})
		my $b = length($req->content // '') ? eval { $JSON->decode($req->content) } : undef;
		$q = ref $b eq 'HASH' ? $b : {};
	}
	local $REQUEST = $req;
	local $VIA = Plugins::MaterialSkin::Away::Listener::callerOf($client);
	my $answered = 0;
	my $send = sub { return if $answered++; _send($client, $response, @_) };   # one answer, however a route calls
	eval { $fn->($q, $send); 1 } or do {
		$log->error("musicd api $path: $@") if $log;
		$send->(500, { error => "The plugin failed: see Lyrion's log" });
	};
}

sub _status {
	my ($q, $done) = @_;
	$done->(200, { app => 'musicd-material', version => eval { Plugins::MaterialSkin::Plugin->getPluginVersion() } // '',
		tailscale => Plugins::MaterialSkin::Away::Tailscale::address(), away => $VIA ? \1 : \0,
		phones => 0 + @{ Plugins::MaterialSkin::Away::Phones::list() } });
}

1;
