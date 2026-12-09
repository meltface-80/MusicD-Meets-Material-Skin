package Slim::Utils::Prefs;
# A stand-in for Lyrion's prefs in the tests: one hash per namespace (%NS; a player's under "client:<id>"), the
# prefs folder $DIR. preferences() is
# exported as Lyrion's is.
use strict;
our (%NS, $DIR);
sub import { no strict 'refs'; *{ caller() . '::preferences' } = \&preferences }
sub preferences { my $ns = shift; bless { h => ($NS{$ns} ||= {}) }, 'Slim::Utils::Prefs::NS' }
sub dir { $DIR }
package Slim::Utils::Prefs::NS;
sub get { $_[0]{h}{ $_[1] } }
sub set { $_[0]{h}{ $_[1] } = $_[2] }
sub client { my ($self, $c) = @_; bless { h => ($self->{h}{ 'client:' . (ref $c ? $c->id : $c) } ||= {}) }, ref $self }
1;
