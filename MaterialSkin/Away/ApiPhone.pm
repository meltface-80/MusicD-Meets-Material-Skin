package Plugins::MaterialSkin::Away::ApiPhone;

# THIS PHONE AS ONE OF LYRION'S PLAYERS (Mallard's ApiPhone.pm, its relay half). Its player: Phones.pm, Relay.pm.
#   POST /musicd/api/phone/hello  {device_id, name, max_rate} → {player_id, name, mode, away}: its player, started
#   POST /musicd/api/phone/bye    {player_id}       → its player stopped (paused first if Lyrion has it playing)
#   GET  /musicd/api/phone/events?player_id=        → the player's commands for the phone (Server-Sent Events)
#   POST /musicd/api/phone/report {player_id, ev, seq, ms, playing, form, volume, muted} → what the phone plays (and its own level)
# [&q=opus[&kbps=128|96]]: the Opus form (256 kbps unless kbps says 128 or 96; Opus::kbpsOf).
#   GET  /musicd/api/phone/track?player_id=&seq=[&q=opus] → one track as Lyrion sent it (bit-perfect), or its Opus (made
#        by the opus helper, never on Lyrion's thread); sent once it is all here (a minute at most), Range by Lyrion's own sender
#   GET  /musicd/api/phone/players                  → the phones' players

use strict;
use Plugins::MaterialSkin::Away::Opus;
use Plugins::MaterialSkin::Away::Phones;

sub routes { ('phone/events' => \&_events, 'phone/track' => \&_track,
	'phone/players' => sub { $_[1]->(200, { players => Plugins::MaterialSkin::Away::Phones::list() }) }) }
sub posts { ('phone/hello' => \&_hello, 'phone/bye' => \&_bye, 'phone/report' => \&_report) }

my $ID = qr/^[0-9a-f]{2}(?::[0-9a-f]{2}){5}$/i;

sub _q { my $v = shift; ref $v eq 'ARRAY' ? $v->[0] : $v }
# The form a request asks for: 0 the file itself, else the Opus bitrate.
sub _opus { my $q = shift; Plugins::MaterialSkin::Away::Opus::kbpsOf(_q($q->{q}), _q($q->{kbps})) }

sub _hello {
	my ($q, $done) = @_;
	my $dev = $q->{device_id} // ''; $dev =~ s/^\s+|\s+$//g;
	return $done->(400, { error => 'device_id required' }) unless Plugins::MaterialSkin::Away::Phones::okDevice($dev);
	my $via = $Plugins::MaterialSkin::Away::Api::VIA;   # over the tailnet (Listener.pm): away from home
	my $out = Plugins::MaterialSkin::Away::Phones::hello({ deviceId => $dev, name => $q->{name}, maxRate => $q->{max_rate}, ip => $via });
	$done->(200, { %$out, away => $via ? \1 : \0 });
}

sub _bye { my ($q, $done) = @_; $done->(200, { ok => Plugins::MaterialSkin::Away::Phones::bye('' . ($q->{player_id} // '')) ? \1 : \0 }) }

sub _events {
	my ($q, $done) = @_;
	my $id = _q($q->{player_id}) // '';
	return $done->(400, { error => 'player_id required' }) unless $id =~ $ID;
	return $done->(404, { error => "That phone isn't playing untouched" }) unless Plugins::MaterialSkin::Away::Phones::relayOf($id);
	$done->(200, { __raw => sub { Plugins::MaterialSkin::Away::Phones::events($id, @_) } });
}

sub _report {
	my ($q, $done) = @_;
	my ($id, $ev) = ('' . ($q->{player_id} // ''), '' . ($q->{ev} // ''));
	return $done->(400, { error => 'player_id and ev required' }) unless $id =~ $ID && $ev =~ /^(?:started|pos|drained|failed|note)$/;
	if ($ev eq 'note') {   # what the phone saw (its player's errors, the fallback): into Lyrion's log, where the owner reads it
		(my $t = '' . ($q->{text} // '')) =~ s/[\r\n]+/ /g;
		Slim::Utils::Log::logger('plugin.musicd-away')->info("phone $id says: " . substr($t, 0, 400));
		return $done->(200, { ok => \1 });
	}
	my $seq = defined $q->{seq} && !ref $q->{seq} && "$q->{seq}" =~ /^-?\d+$/ ? 0 + $q->{seq} : undef;
	my $ms = defined $q->{ms} && !ref $q->{ms} && "$q->{ms}" =~ /^-?\d+(?:\.\d+)?$/ ? 0 + $q->{ms} : 0;
	my $ok = Plugins::MaterialSkin::Away::Phones::report($id, { ev => $ev, seq => $seq, ms => $ms, playing => $q->{playing} ? 1 : 0, form => $q->{form},
		(exists $q->{volume} ? (volume => $q->{volume}, muted => $q->{muted}) : ()) });   # its own volume (item 260)
	$done->(200, { ok => $ok ? \1 : \0 });
}

sub _track {
	my ($q, $done) = @_;
	my $id = _q($q->{player_id}) // '';
	my $seq = _q($q->{seq}) // '';
	my $opus = _opus($q);
	my $relay = $id =~ $ID ? Plugins::MaterialSkin::Away::Phones::relayOf($id) : undef;
	return $done->(404, { error => 'No such track' }) unless $relay && $seq =~ /^\d+$/ && $relay->item($seq, $opus);
	$relay->whole($seq, $opus, 60, sub {
		my $it = $relay->item($seq, $opus);
		return $done->(503, { error => "The track isn't all here" }) unless shift && $it;
		$done->(200, { __file => $it->{file}, type => $it->{mime} }, { 'X-Content-Type-Options' => 'nosniff' });
	});
}

1;
