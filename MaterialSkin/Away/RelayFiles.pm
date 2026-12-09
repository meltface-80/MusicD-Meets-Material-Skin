package Plugins::MaterialSkin::Away::Relay;

# THE RELAY'S TRACKS AS FILES THE PHONE FETCHES (split from Relay.pm, the same package, to keep each file under the
# length line): an item as Lyrion sent it, or its Opus made once from the whole file and kept beside it (Opus.pm, by its
# helper off Lyrion's thread); waiting for one to be whole, each caller with its own deadline; what the phone plays now.

use strict;
use Time::HiRes ();
use Plugins::MaterialSkin::Away::Opus;

# Item [n] as Opus at [kbps] (Opus.pm; 256 unless 128 or 96), made once from the whole file and kept beside it.
sub _opusOf {
	my ($self, $n, $kbps) = @_;
	my $it = $self->{items}{$n} or return undef;
	my $k = Plugins::MaterialSkin::Away::Opus::bitrate($kbps);
	return $it->{opus}{$k} if $it->{opus} && $it->{opus}{$k};
	my $a = $it->{opus}{$k} = { file => "$it->{file}." . ($k == 256 ? '' : "$k.") . 'opus', mime => 'audio/ogg', size => 0, done => 0, failed => 0, waiters => [] };
	my $go = sub {
		my $type = Plugins::MaterialSkin::Away::Slimproto::typeFor($it->{fmt}, $it->{pcmSize}, $it->{head});
		if (!$self->{items}{$n} || $it->{failed} || !$type) { $a->{failed} = $a->{done} = 1; return _wake($a) }
		Plugins::MaterialSkin::Away::Opus::make($type, $it->{file}, $a->{file}, sub {
			$a->{failed} = 1 unless $_[0];
			$a->{size} = -s $a->{file} || 0;
			$a->{done} = 1;
			_wake($a);
		}, undef, $k);
	};
	# From the whole file: an MP4 (ALAC) names its frames at its end.
	if ($it->{done}) { $go->() } else { push @{ $it->{waiters} }, $go }
	return $a;
}

sub _art { my ($self, $n, $opus) = @_; $opus ? $self->_opusOf($n, $opus) : $self->{items}{$n} }

# An item, for the route that serves it: { mime, done, size, file }; undef when there is none.
sub item {
	my ($self, $n, $opus) = @_;
	my $a = $self->_art($n, $opus) or return undef;
	return { mime => $a->{mime}, done => $a->{done}, size => $a->{size}, file => $a->{file}, failed => $a->{failed} };
}

# [cb]->(1) once item [n] (its Opus) is all here and good, ->(0) when it isn't within [secs].
sub whole {
	my ($self, $n, $opus, $secs, $cb) = @_;
	my $a = $self->_art($n, $opus);
	return $cb->($a && !$a->{failed} ? 1 : 0) if !$a || $a->{done};
	# each caller's deadline is its OWN timer (item 229): killing them by the item took every other caller's away, and one
	# whose track never came then waited for good
	my ($answered, $mine) = (0, {});
	my $once = sub { return if $answered++; Slim::Utils::Timers::killTimers($mine, \&_wholeLate); $cb->(@_) };
	push @{ $a->{waiters} }, sub { $once->($a->{failed} ? 0 : 1) };
	Slim::Utils::Timers::setTimer($mine, Time::HiRes::time() + $secs, \&_wholeLate, $once);
}
sub _wholeLate { $_[1]->(0) }

# What the phone plays now, for Now playing's quality line: as Opus or the file ({form}), and Lyrion's gain for it.
sub nowPlaying {
	my $self = shift;
	if (my $c = $self->{current}) { return { form => $c->{form}, gainDb => $c->{gainDb}, id => $c->{tid} } }
	my ($next) = sort { $b->{seq} <=> $a->{seq} } values %{ $self->{items} };
	my ($kbps) = $next && $next->{opus} ? sort { $b <=> $a } keys %{ $next->{opus} } : ();
	return $kbps ? { form => Plugins::MaterialSkin::Away::Opus::form($kbps), gainDb => $next->{gainDb} } : undef;
}

1;
