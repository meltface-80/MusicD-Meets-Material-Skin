package Slim::Networking::Async::HTTP;
# A stand-in for Lyrion's async HTTP client in the tests: send_request() only records what was asked (@SENT: [args]);
# the test answers with finish($i, $code, $bytes) (the body written to saveAs, then onBody) or fail($i, $why).
use strict;
our @SENT;
sub new { bless {}, shift }
sub send_request { my ($self, $args) = @_; $self->{args} = $args; push @SENT, $self; return }
sub response { $_[0]->{response} }
sub finish {
	my ($i, $code, $bytes) = @_;
	my $self = $SENT[$i] or die "no request $i";
	if (defined $bytes && $self->{args}{saveAs}) { open(my $fh, '>', $self->{args}{saveAs}) or die $!; binmode $fh; print {$fh} $bytes; close $fh }
	$self->{response} = bless { code => $code }, 'Slim::Networking::Async::HTTP::Response';
	$self->{args}{onBody}->($self);
}
sub fail { my ($i, $why) = @_; my $self = $SENT[$i]; $self->{args}{onError}->($self, $why) }
package Slim::Networking::Async::HTTP::Response;
sub code { $_[0]->{code} }
1;
