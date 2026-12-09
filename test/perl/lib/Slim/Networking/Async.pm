package Slim::Networking::Async;
# A stand-in for Lyrion's async connections in the tests: open() connects at once to one end of a socket pair; the test
# holds the other (@OPENED: [args, its end]) to play the far side. With $REFUSE set, onError is called instead.
use strict;
use Socket;
use IO::Handle;
our (@OPENED, $REFUSE);
sub new { bless {}, shift }
sub open {
	my ($self, $args) = @_;
	if ($REFUSE) { return $args->{onError}->($self, 'refused') }
	socketpair(my $mine, my $far, AF_UNIX, SOCK_STREAM, PF_UNSPEC) or die "socketpair: $!";
	$_->autoflush(1) for $mine, $far;
	$mine->blocking(0);   # Lyrion's sockets are non-blocking
	$self->{socket} = $mine;
	push @OPENED, [$args, $far];
	$args->{onConnect}->($self);
}
sub socket { $_[0]->{socket} }
1;
