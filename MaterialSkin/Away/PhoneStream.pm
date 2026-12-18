package Plugins::MaterialSkin::Away::PhoneStream;

# A TRACK SENT AS IT IS MADE (Mallard's PhoneFiles::stream; owner, 18 Dec: "Mallard seems to be smoother ... users
# complain playback isn't instant ... or fails to play altogether"). A track the phone asks for by its id (/phone/file)
# whose Opus isn't made yet was held until it was whole (3 minutes at most): a long or 24/96 track, or a slow server, kept
# the phone silent, or past its patience. Now its making begins (PhoneFiles::prepare) and the phone is sent the Opus AS
# THE HELPER WRITES IT ("<out>.part", renamed whole when done: read on from the same place), a piece at a time as the
# phone takes it (never more than QUEUE waiting in Lyrion's output), the answer closed when it is all sent. Nothing is
# said until HEAD bytes are there (or the track is made): a making that fails before then is a 502, never a "200" with
# no audio. One that fails part-way is CUT SHORT, never ended as if whole; so is one begun on a growing file let go since.
# Its length isn't known while it grows, so a Range (a seek) is answered whole by PhoneFiles::serve (ApiPhone.pm).
#   send($id, $opus, $httpClient, $response)   the route's own (Api.pm __raw)
#   pick($final, $grow)                        pure: what to read now: (path, made whole) or ()

use strict;
use Time::HiRes ();
use Plugins::MaterialSkin::Away::PhoneFiles;

use constant QUEUE => 512 * 1024;
use constant PIECE => 256 * 1024;
use constant HEAD  => 32 * 1024;
use constant WAIT  => 180;   # PhoneFiles' WAIT_MAKE: no bytes in this long, the phone told to ask again

# The file to read now: the made one once whole ([final]: [path, type], path '' when the making failed), else the
# growing one ([grow]: { path }); () for none yet.
sub pick {
	my ($final, $grow) = @_;
	return ($final->[0], 1) if $final && length $final->[0];
	return ($grow->{path}, 0) if !$final && $grow && $grow->{path};
	return ();
}

sub send {
	my ($id, $opus, $httpClient, $response) = @_;
	my $out = Plugins::MaterialSkin::Away::PhoneFiles::opusFile($id, $opus);
	my ($final, $sent, $headed, $began, $gen) = (undef, 0, 0, time(), 0);
	Plugins::MaterialSkin::Away::PhoneFiles::prepare($id, $opus, sub { my ($path, $type) = @_; $final = [ $path // '', $type // '' ] });
	my $tick; $tick = sub {
		return undef $tick unless $httpClient->connected;
		my $grow = Plugins::MaterialSkin::Away::PhoneFiles::growing($out);
		my ($path, $whole) = pick($final, $grow);
		# begun on a growing file that has since been let go (its making ended badly, or began again): cut short
		if ($headed && $gen && !$final && (!$grow || $grow->{gen} != $gen)) { _cut($httpClient); return undef $tick }
		if (!$headed) {
			if (($final && !length $final->[0]) || (!$path && time() - $began > WAIT)) {
				my $b = '{"error":"' . ($final ? "Couldn't make the track's Opus" : 'The track is still being made: ask again') . '"}';
				$response->code($final ? 502 : 503);
				$response->content_type('application/json; charset=utf-8');
				$response->header('Connection' => 'close');
				Plugins::MaterialSkin::Away::Api::reply($httpClient, $response, \$b);
				return undef $tick;
			}
			return Slim::Utils::Timers::setTimer(undef, Time::HiRes::time() + 0.2, $tick) unless $path && ($whole || (-s $path || 0) >= HEAD);
			$response->code(200);
			$response->content_type('audio/ogg');
			$response->header('Cache-Control' => 'no-store, no-transform');
			$response->header('X-Content-Type-Options' => 'nosniff');
			$response->header('Connection' => 'close');
			my $none = '';
			Slim::Web::HTTP::addHTTPResponse($httpClient, $response, \$none, 1, 1);
			($headed, $gen) = (1, $whole ? 0 : $grow->{gen});
		}
		my $queued = 0;
		$queued += $_->{length} - $_->{offset} for @{ $Slim::Web::HTTP::outbuf{$httpClient} || [] };
		my $got = 0;
		if ($queued < QUEUE && $path) {
			my $from = -e $path ? $path : $out;   # renamed under us once whole: the same bytes, at the same place
			if (open(my $fh, '<', $from)) {
				binmode $fh;
				seek($fh, $sent, 0);
				$got = read($fh, my $buf, PIECE) || 0;
				close $fh;
				if ($got) { $sent += $got; Slim::Web::HTTP::addHTTPResponse($httpClient, $response, \$buf, 0, 1) }
			}
		}
		if (!$got && $final && !length $final->[0]) { _cut($httpClient); return undef $tick }   # failed part-way
		if (!$got && $final && $sent >= (-s $final->[0] || 0)) {   # all of it sent
			my $none = '';
			Slim::Web::HTTP::addHTTPResponse($httpClient, $response, \$none, 0, 0);
			return undef $tick;
		}
		Slim::Utils::Timers::setTimer(undef, Time::HiRes::time() + ($got ? 0.01 : 0.1), $tick);
	};
	$tick->();
	return 1;
}

sub _cut { my $c = shift; eval { Slim::Web::HTTP::closeHTTPSocket($c) } }

1;
