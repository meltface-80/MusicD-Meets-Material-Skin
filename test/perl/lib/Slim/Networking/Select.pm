package Slim::Networking::Select;
# A stand-in for Lyrion's select loop in the tests: what is registered is kept; a test runs a socket's reader by hand
# (readable($sock)), and what is written without blocking is written at once.
use strict;
our (%READ, %WRITE);
sub addRead { my ($s, $cb) = @_; $READ{$s} = [$s, $cb] }
sub removeRead { delete $READ{ $_[0] } }
sub addWrite { my ($s, $cb) = @_; $WRITE{$s} = [$s, $cb] }
sub removeWrite { delete $WRITE{ $_[0] } }
sub addError { }
sub writeNoBlock { my ($s, $ref) = @_; syswrite($s, $$ref) }
# Run [sock]'s reader once (the loop found it readable).
sub readable { my $s = shift; my $r = $READ{$s} or return 0; $r->[1]->($r->[0]); 1 }
sub reset { %READ = (); %WRITE = () }
1;
