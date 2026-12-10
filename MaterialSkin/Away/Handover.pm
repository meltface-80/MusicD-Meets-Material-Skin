package Plugins::MaterialSkin::Away::Handover;

# THE QUEUE GOES WITH THE PHONE, HOME AND AWAY (Mallard's Transfer.pm and ApiPhoneHand.pm; owner, 10 Dec: "mallard has
# a function for auto transfering the queue ... see if it'll work here"). Here the phone is one of Lyrion's own players,
# so a handover is Lyrion's queue copied from one player to another, all on Lyrion:
#   POST /musicd/api/phone/take {player_id, stop_home} → {ok, count, start, room, name} | {none, why}
#        leaving home: the queue of the LAST ZONE THAT PLAYED, on the phone's player, at the same track, NOT PLAYING
#        (Play goes on from the same place in it); with stop_home, that zone is then stopped and its queue cleared.
#        Not while the phone's own player plays (its music is its own).
#   POST /musicd/api/phone/give {player_id, home_zone} → {ok, count, start, room, name} | {none, why} | 409 {playing}
#        home again: the phone's queue on [home_zone] (else the last zone that played), NOT PLAYING, from the same
#        place; a zone playing now is left to it (someone is listening).
#   GET  /musicd/api/phone/zones → {zones: [{id, name}], last}: the players a queue can go to (not phones'), for Settings.
# The switches are the app's (its Settings): it asks only when they are on. Up to 100 tracks before the current one and
# 400 after, in Lyrion's play order (the copy doesn't shuffle again; its repeat goes with it). The last zone that played
# is Lyrion's own news (a new track, a resume) of any player but a phone's, the group's master when synced.
#   init($log), played($id), lastZone(), window($cur, $total), copy($from, $to), seekDue($id, $url)

use strict;
use Slim::Utils::Prefs;
use Plugins::MaterialSkin::Away::Phones;

use constant BEFORE => 100;
use constant AFTER  => 400;
use constant SEEK_FOR_S => 6 * 3600;   # a place kept for Play this long at most

my $log;
my %seek;   # player id → { url, secs, until }: where Play should go on from, once that track starts

sub _prefs { preferences('plugin.musicd-away') }

sub init {
	$log = shift;
	Slim::Control::Request::subscribe(\&_heard, [['playlist'], [qw(newsong pause)]]);
}

sub posts { ('phone/take' => \&_take, 'phone/give' => \&_give) }
sub routes { ('phone/zones' => \&_zones) }

# A player's news: kept as the last zone that played when it plays now; a kept place taken when its track starts.
sub _heard {
	my $req = shift;
	my $client = eval { $req->client } or return;
	my $m = eval { $client->master } || $client;
	my $mode = eval { Slim::Player::Source::playmode($m) } // '';
	played(eval { $m->id }) if $mode eq 'play';
	if (eval { $req->isCommand([['playlist'], ['newsong']]) }) {
		my $url = eval { Slim::Player::Playlist::song($client)->url };
		if (defined(my $secs = seekDue($client->id, $url))) { $client->execute(['time', $secs]) }
	}
}

# [id] played: kept, unless it is a phone's.
sub played {
	my $id = shift;
	return unless defined $id && length $id && !Plugins::MaterialSkin::Away::Phones::isPhonePlayer($id);
	my $p = _prefs();
	$p->set('lastZone', $id) unless ($p->get('lastZone') // '') eq $id;
}

sub lastZone { my $id = _prefs()->get('lastZone'); defined $id && !ref $id ? "$id" : '' }

# The place to go on from when [id] starts [url], once (then forgotten, as is one too old or for another track).
sub seekDue {
	my ($id, $url) = @_;
	my $s = delete $seek{ $id // '' } or return undef;
	return undef unless defined $url && $url eq $s->{url} && time() < $s->{until};
	return $s->{secs} > 0 ? $s->{secs} : undef;
}

# The part of a queue of [total] tracks, playing [cur], that is copied: (first, count, the current one's place in it).
sub window {
	my ($cur, $total) = @_;
	$cur = 0 unless defined $cur && $cur >= 0 && $cur < $total;
	my $first = $cur > BEFORE ? $cur - BEFORE : 0;
	my $last = $cur + AFTER < $total ? $cur + AFTER : $total - 1;
	return ($first, $last - $first + 1, $cur - $first);
}

sub _result { my ($req, $k) = @_; my $v = eval { $req->getResult($k) }; $v }

# [from]'s queue copied to [to], not playing, at the same track, the place in it kept for Play. Undef: [from]'s queue is
# empty; else { count, start }.
sub copy {
	my ($from, $to) = @_;
	my $st = $from->execute(['status', '-', 1]);
	my $total = 0 + (_result($st, 'playlist_tracks') // 0) or return undef;
	my ($first, $count, $start) = window(_result($st, 'playlist_cur_index'), $total);
	my $secs = _result($st, 'time') // 0;
	my $repeat = 0 + (_result($st, 'playlist repeat') // 0);
	my $rows = _result($from->execute(['status', $first, $count, 'tags:u']), 'playlist_loop') || [];
	my @urls = grep { defined && length } map { ref $_ eq 'HASH' ? $_->{url} : undef } @$rows;
	return undef unless @urls;
	$start = $#urls if $start > $#urls;
	$to->execute(['power', 1, 1]) unless eval { $to->power };
	$to->execute(['stop']);   # a load without playing is Lyrion's only for a stopped player (playlist jump's noplay)
	$to->execute(['playlist', 'shuffle', 0]);
	$to->execute(['playlist', 'repeat', $repeat]);
	$to->execute(['playlist', 'clear']);
	$to->execute(['playlist', 'addtracks', 'listRef', \@urls]);
	$to->execute(['playlist', 'jump', $start, undef, 1]);
	$seek{ $to->id } = { url => $urls[$start], secs => ($secs =~ /^\d+(?:\.\d+)?$/ ? 0 + $secs : 0), until => time() + SEEK_FOR_S };
	return { count => scalar @urls, start => $start };
}

sub _client { my $id = shift // ''; length $id ? Slim::Player::Client::getClient($id) : undef }
sub _zone { my $c = _client(shift); $c && !Plugins::MaterialSkin::Away::Phones::isPhonePlayer($c->id) ? $c : undef }
sub _mode { my $c = shift; eval { Slim::Player::Source::playmode($c) } // '' }
sub _said { my ($c, $n) = @_; { ok => \1, count => $n->{count}, start => $n->{start}, room => '' . $c->id, name => '' . (eval { $c->name } // '') } }

sub _take {
	my ($q, $done) = @_;
	my $phone = _client($q->{player_id}) or return $done->(404, { error => "The phone's player isn't with Lyrion" });
	return $done->(200, { none => \1, why => 'The phone is playing' }) if _mode($phone) eq 'play';
	my $from = _zone(lastZone()) or return $done->(200, { none => \1, why => 'No zone has played yet' });
	my $n = eval { copy($from, $phone) } or return $done->(200, { none => \1, why => "Nothing is queued in " . (eval { $from->name } // 'the zone') });
	if ($q->{stop_home} && "$q->{stop_home}" !~ /^(?:0|false)$/i) { $from->execute(['stop']); $from->execute(['playlist', 'clear']) }
	$log->info("the queue of " . $from->id . " went with the phone " . $phone->id) if $log;
	$done->(200, _said($from, $n));
}

sub _give {
	my ($q, $done) = @_;
	my $phone = _client($q->{player_id}) or return $done->(404, { error => "The phone's player isn't with Lyrion" });
	my $to = _zone($q->{home_zone}) || _zone(lastZone()) or return $done->(200, { none => \1, why => 'No home zone to give it to' });
	return $done->(409, { error => (eval { $to->name } // 'The zone') . ' is playing', playing => \1, room => '' . $to->id, name => '' . (eval { $to->name } // '') })
		if _mode($to) eq 'play';
	my $n = eval { copy($phone, $to) } or return $done->(200, { none => \1, why => "Nothing is queued on the phone" });
	$log->info("the phone " . $phone->id . " gave its queue to " . $to->id) if $log;
	$done->(200, _said($to, $n));
}

sub _zones {
	my ($q, $done) = @_;
	my @z = map { { id => '' . $_->id, name => '' . (eval { $_->name } // $_->id) } }
		grep { !Plugins::MaterialSkin::Away::Phones::isPhonePlayer($_->id) } Slim::Player::Client::clients();
	$done->(200, { zones => [ sort { lc $a->{name} cmp lc $b->{name} } @z ], last => lastZone() });
}

1;
