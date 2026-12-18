package Plugins::MaterialSkin::Away::PhoneFiles;

# THE PHONE'S TRACKS, KEPT AHEAD (Mallard's PhoneFiles.pm, its library half). Lyrion hands a player one track ahead; a
# phone that caches more asks how many and in which form (/phone/ahead), and from then on the plugin keeps that many
# tracks past the playing one READY — the library file itself, or its Opus made once by the opus helper (never on
# Lyrion's thread) and kept in <Lyrion's cache>/musicd-away-phone, 2 GB at most, the least recently used going first —
# again each time Lyrion moves on. The phone fetches each by its id (/phone/file) into its own cache, and plays every
# library track by its id (identify, for the relay's add; Mallard's): one not made yet is sent as it is made
# (PhoneStream.pm); only a start part-way into one not made whole plays the player's bytes.
# Streaming services' tracks aren't kept ahead: the phone plays them as the player's bytes.
# NO RACES: a phone has ONE want, changed in place; each keeping run carries the want's generation and stops when a
# newer one began; one making per file (its waiters share it); the Opus is renamed into place whole by its helper.
#   init($log), ahead($client, $count, $opus, $cb, $have), forget($player), identify($client, $fresh, $cb), ready($id, $opus),
#   serve($id, $opus, $send), prepare($id, $opus, $done), growing($out), at($client, $trackId, $ms, $playing, $cb)
#   own($row), playingOf($rows), idsAhead($rows), namesAhead($rows), queueIndexOf($rows, $id), mimeOf($type)   (pure)

use strict;
use File::Spec::Functions qw(catdir catfile);
use Time::HiRes ();
use Plugins::MaterialSkin::Away::Opus;

our $MAX_BYTES = 2 * 1024 * 1024 * 1024;   # the kept Opus at most (a test lowers it)
use constant MAX_COUNT => 50;
use constant WANT_FOR  => 6 * 3600;   # a phone's ask holds this long without being repeated
use constant WAIT_MAKE => 180;        # a fetch waits this long for its track to be ready

my $log;
our $DIR;     # where the Opus are kept (init; a test sets its own)
my %want;     # player id → { player, count, opus, at, gen, have }
my %making;   # Opus file → [ waiters ] while its helper runs
my %grow;     # Opus file → { path, gen } while its helper writes it (readable as it grows: PhoneStream.pm)
my $GEN = 0;  # each making's own number: an answer begun on one growing file never goes on with another

sub init {
	$log = shift;
	$DIR //= catdir(Slim::Utils::Prefs::preferences('server')->get('cachedir') || '/tmp', 'musicd-away-phone');
	mkdir $DIR;
	# Whatever moves the window: a new track, a jump, and the queue's own changes.
	Slim::Control::Request::subscribe(\&_moved, [['playlist'], [qw(newsong jump index move delete addtracks loadtracks inserttracks shuffle clear zap)]]);
}

# ---- pure ---------------------------------------------------------------------------------------------------------------
# A queue row that is a library FILE: its id, else undef.
sub own {
	my $row = shift;
	return undef unless ref $row eq 'HASH' && defined $row->{id} && "$row->{id}" =~ /^\d+$/;
	return undef if $row->{remote} && $row->{remote} ne '0';
	return undef if defined $row->{url} && length $row->{url} && $row->{url} !~ /^file:/i;
	return '' . $row->{id};
}
# The playing one of [rows] (the first), named, when it is a library file: { id, title, artist, album }, else undef.
sub playingOf {
	my $rows = shift;
	my $row = ref $rows eq 'ARRAY' ? $rows->[0] : undef;
	my $id = own($row);
	return defined $id ? { id => $id, map { ($_ => '' . ($row->{$_} // '')) } qw(title artist album) } : undef;
}
# The library ids of [rows] after the first (the playing one), each once, in order; [max] at most when given.
sub idsAhead {
	my ($rows, $max) = @_;
	my (%had, @out);
	for my $row (@{ ref $rows eq 'ARRAY' ? $rows : [] }[1 .. $#{ ref $rows eq 'ARRAY' ? $rows : [] }]) {
		my $id = own($row);
		push @out, $id if defined $id && !$had{$id}++;
		last if $max && @out >= $max;
	}
	return \@out;
}
# Each of them named: { id => { title, artist, album } } (what the phone shows while it plays on by itself).
sub namesAhead {
	my $rows = shift;
	my %out;
	for my $row (@{ ref $rows eq 'ARRAY' ? $rows : [] }[1 .. $#{ ref $rows eq 'ARRAY' ? $rows : [] }]) {
		my $id = own($row);
		$out{$id} //= { map { ($_ => '' . ($row->{$_} // '')) } qw(title artist album) } if defined $id;
	}
	return \%out;
}
# Where track [id] is in Lyrion's queue: among [rows] (`status -`, the playing one first) the first that is it, by its
# `playlist index`; undef when the queue hasn't it.
sub queueIndexOf {
	my ($rows, $id) = @_;
	return undef unless defined $id && length $id;
	for my $row (@{ ref $rows eq 'ARRAY' ? $rows : [] }) {
		next unless ref $row eq 'HASH' && defined $row->{'playlist index'};
		my $rid = own($row);
		return 0 + $row->{'playlist index'} if defined $rid && $rid eq $id;
	}
	return undef;
}
my %MIME = (flc => 'audio/flac', mp3 => 'audio/mpeg', mp4 => 'audio/mp4', alc => 'audio/mp4', aac => 'audio/aac', wav => 'audio/wav',
	aif => 'audio/aiff', ogg => 'audio/ogg', ops => 'audio/ogg', wvp => 'audio/x-wavpack', dsf => 'audio/x-dsf', dff => 'audio/x-dff', ape => 'audio/x-ape');
sub mimeOf { $MIME{ lc(shift // '') } || 'application/octet-stream' }
# Track [id]'s Opus at [kbps] (256 unless 128 or 96).
sub opusFile { my ($id, $kbps) = @_; my $b = Plugins::MaterialSkin::Away::Opus::bitrate($kbps); catfile($DIR, $b == 256 ? "$id.ogg" : "$id-$b.ogg") }

# ---- Lyrion ---------------------------------------------------------------------------------------------------------------
# One of Lyrion's own commands for [client], answered now (its results), undef when it fails.
sub _ask { my ($client, $cmd) = @_; my $r = eval { Slim::Control::Request::executeRequest($client, $cmd) }; $r ? eval { $r->getResults } : undef }
sub _rows { my ($client, $n) = @_; my $r = _ask($client, ['status', '-', $n, 'tags:ual']); $r && ref $r->{playlist_loop} eq 'ARRAY' ? $r->{playlist_loop} : [] }
# Library track [id]'s file and Lyrion's type for it, or () when Lyrion hasn't it as a file.
sub _file {
	my $id = shift;
	my $t = eval { Slim::Schema->find('Track', $id) };
	return () unless $t && !$t->remote;
	my $path = Slim::Utils::Misc::pathFromFileURL($t->url);
	return $path && -f $path ? ($path, $t->content_type) : ();
}

# ---- the tracks -----------------------------------------------------------------------------------------------------------
# Whether track [id] is ready now in its form ([opus], else the file itself).
sub ready {
	my ($id, $opus) = @_;
	return 0 unless defined $id && $id =~ /^\d+$/;
	return -s opusFile($id, $opus) ? 1 : 0 if $opus;
	my ($path) = _file($id);
	return $path ? 1 : 0;
}

# The next [count] library tracks after the playing one for [client] ({ id, title, artist, album }), and the playing
# one named (playingOf; what the phone shows while it plays on by itself), to [cb]; from now on that many kept ready in
# [opus]'s form (0: the file itself), but for those the phone holds already ([have], track ids: a file fetched at home
# plays on away, so its Opus is made only once the phone has let it go, owner, 14 Dec).
sub ahead {
	my ($client, $count, $opus, $cb, $have) = @_;
	my $n = int($count || 0); $n = 0 if $n < 0; $n = MAX_COUNT if $n > MAX_COUNT;
	return $cb->([]) unless $client;
	my $player = $client->id;
	unless ($n) { delete $want{$player}; return $cb->([]) }   # 0: the phone keeps none ahead any more
	my $w = $want{$player} ||= { player => $player, gen => 0 };
	@$w{qw(count opus at)} = ($n, ($opus ? Plugins::MaterialSkin::Away::Opus::bitrate($opus) : 0), time());
	$w->{have} = { map { ($_ => 1) } grep { defined && /^\d+$/ } @{ ref $have eq 'ARRAY' ? $have : [] } };
	$w->{gen}++;
	my $rows = _rows($client, $n + 1);
	my ($ids, $names) = (idsAhead($rows, $n), namesAhead($rows));
	$cb->([ map { +{ id => $_, %{ $names->{$_} || {} } } } @$ids ], playingOf($rows));
	_keep($w, $ids);
}

# A phone said hello (Phones.pm, ApiPhone.pm): what it asked before is forgotten, its form above all — the file, asked on
# Lyrion's subnet, would otherwise be told to it away until it asks again (24/96 FLAC over mobile data, owner, 14 Dec).
# Until it asks, its tracks are the player's bytes, in the form it asks them in.
sub forget { my $id = shift; delete $want{$id} if defined $id; Slim::Utils::Timers::killTimers($id, \&_again) if defined $id }

# Lyrion moved on (or the queue changed) for a phone that asked: its tracks ahead kept again once the burst of events
# has settled (one timer per player: killed before it is set again).
sub _moved {
	my $client = eval { $_[0]->client } or return;
	my $id = $client->id;
	my $w = $want{$id} or return;
	return delete $want{$id} if time() - $w->{at} > WANT_FOR;
	Slim::Utils::Timers::killTimers($id, \&_again);
	Slim::Utils::Timers::setTimer($id, Time::HiRes::time() + 1, \&_again);
}
sub _again {
	my $id = shift;
	my $w = $want{$id} or return;
	my $client = Slim::Player::Client::getClient($id) or return;
	$w->{gen}++;
	_keep($w, idsAhead(_rows($client, $w->{count} + 1), $w->{count}));
}

# [ids] made ready one at a time, in order (a small server can't make five Opus at once); a newer run supersedes it.
sub _keep {
	my ($w, $ids) = @_;
	my $gen = $w->{gen};
	my @todo = grep { !$w->{have}{$_} } @$ids;   # what the phone holds already isn't made
	my $next; $next = sub {
		my $id = shift @todo;
		return undef $next if !defined $id || $w->{gen} != $gen || !$want{ $w->{player} } || $want{ $w->{player} } != $w;
		prepare($id, $w->{opus}, sub { $next->() if $next });
	};
	$next->();
}

# Track [id] ready in its form: [done]->(path, content type), or ->() when it can't be.
sub prepare {
	my ($id, $opus, $done) = @_;
	my ($path, $type) = _file($id);
	return $done->() unless $path;
	return $done->($path, mimeOf($type)) unless $opus;
	my $out = opusFile($id, $opus);
	if (-s $out) { utime(undef, undef, $out); return $done->($out, 'audio/ogg') }
	if (my $w = $making{$out}) { push @$w, $done; return }
	return $done->() unless Plugins::MaterialSkin::Away::Opus::canMake($type);
	my $waiting = $making{$out} = [$done];
	my $began = Time::HiRes::time();
	$grow{$out} = { path => "$out.part", gen => ++$GEN };   # the helper writes "<out>.part", renamed when whole
	Plugins::MaterialSkin::Away::Opus::make($type, $path, $out, sub {
		my ($ok, $why) = @_;
		delete $making{$out}; delete $grow{$out};
		if ($ok) { $log->info(sprintf('phone: track %s made Opus in %.1f s', $id, Time::HiRes::time() - $began)) if $log; _prune() }
		else { $log->warn("phone: no Opus for track $id: " . ($why // '?')) if $log }
		$_->($ok ? ($out, 'audio/ogg') : ()) for @$waiting;
	}, undef, $opus);
}

# The Opus being made for [out] now: { path, gen } (its growing file, and that making's number), or undef.
sub growing { my $g = $grow{ shift // '' }; $g ? { %$g } : undef }

# Which track Lyrion streams to the relay player [client] (Relay.pm, at its strm s): [cb]->(id, start ms, ready, form) —
# undef for none (not a library file, or a start Lyrion names only by bytes). EVERY library track is told by its id
# (Mallard's): the phone plays it from its cache, else from the plugin as it is made (PhoneStream.pm), never waiting for
# Lyrion's whole stream and its Opus. [ready]: made whole in the form the phone keeps (a start part-way can seek in it);
# that form's making begins now for the playing one too, so the phone's fetch finds it under way.
sub identify {
	my ($client, $fresh, $cb) = @_;
	my $w = $want{ $client->id };
	my $song = eval { $client->streamingSong };
	my $track = $song && eval { $song->currentTrack } or return $cb->(undef);
	my $seek = eval { $song->seekdata };
	my $startMs = 0;
	if (ref $seek eq 'HASH' && ($seek->{timeOffset} || $seek->{sourceStreamOffset} || $seek->{restartOffset})) {
		return $cb->(undef) unless $seek->{timeOffset} && $seek->{timeOffset} > 0;
		$startMs = int(1000 * $seek->{timeOffset});
	}
	my $id = own({ id => eval { $track->id }, url => eval { $track->url } // '', remote => eval { $track->remote } ? 1 : 0 });
	return $cb->(undef) unless defined $id;
	my $opus = $w ? $w->{opus} : 0;
	my $isReady = $w ? ready($id, $opus) : 0;   # no form said yet: never "ready" (the relay keeps Lyrion's stream for a start part-way)
	prepare($id, $opus, sub {}) if $w && $opus && !$isReady;
	$cb->($id, $startMs, $isReady, Plugins::MaterialSkin::Away::Opus::form($opus));
}

# Track [id] for the phone: ready now, or once made (WAIT_MAKE at most). [send]->(code, path, type, why).
sub serve {
	my ($id, $opus, $send) = @_;
	return $send->(400, undef, undef, 'track id required') unless defined $id && $id =~ /^\d+$/;
	my ($answered, $mine) = (0, {});
	my $once = sub { return if $answered++; Slim::Utils::Timers::killTimers($mine, \&_late); $send->(@_) };
	Slim::Utils::Timers::setTimer($mine, Time::HiRes::time() + WAIT_MAKE, \&_late, $once);
	prepare($id, $opus, sub {
		my ($path, $type) = @_;
		$path ? $once->(200, $path, $type) : $once->(502, undef, undef, $opus ? "Couldn't make the track's Opus" : "Lyrion hasn't the track");
	});
}
sub _late { $_[1]->(503, undef, undef, 'The track is still being made: ask again') }

# The phone played on by itself from its cache while Lyrion couldn't be reached and is back: Lyrion goes where the phone
# is (track [tid], [ms] into it, [playing] or paused). [cb]->(code, answer).
sub at {
	my ($client, $tid, $ms, $playing, $cb) = @_;
	my $r = _ask($client, ['status', '-', 100, 'tags:u']) or return $cb->(503, { error => "Lyrion didn't answer" });
	my $rows = ref $r->{playlist_loop} eq 'ARRAY' ? $r->{playlist_loop} : [];
	my $n = queueIndexOf($rows, $tid);
	return $cb->(409, { error => "That track isn't in Lyrion's queue" }) unless defined $n;
	my $cur = @$rows && defined $rows->[0]{'playlist index'} ? 0 + $rows->[0]{'playlist index'} : -1;
	my $secs = ($ms || 0) / 1000;
	unless ($cur == $n && abs(($r->{time} // 0) - $secs) < 5) {   # in step already: only its playing
		_ask($client, ['playlist', 'index', $n]) if $cur != $n;
		_ask($client, ['time', sprintf('%.1f', $secs)]) if $secs >= 2;
	}
	Slim::Utils::Timers::killTimers($client, \&_pause);
	if ($playing) { _ask($client, ['play']) unless ($r->{mode} // '') eq 'play' && $cur == $n }
	# paused on the phone: Lyrion paused once the track is under way again (a pause while it restarts the track is lost)
	else { Slim::Utils::Timers::setTimer($client, Time::HiRes::time() + 2, \&_pause) }
	$cb->(200, { ok => \1, index => 0 + $n });
}
sub _pause { _ask(shift, ['pause', 1]) }

# The kept Opus within $MAX_BYTES, the least recently used first out (a file being made is "<out>.part": never counted).
sub _prune {
	opendir(my $dh, $DIR) or return;
	my @f = map { my $p = catfile($DIR, $_); my @s = stat $p; @s ? [ $p, $s[7], $s[9] ] : () } grep { /^\d+(?:-\d+)?\.ogg$/ } readdir $dh;
	closedir $dh;
	my $total = 0; $total += $_->[1] for @f;
	for my $f (sort { $a->[2] <=> $b->[2] } @f) { last if $total <= $MAX_BYTES; unlink $f->[0]; $total -= $f->[1] }
}

1;
