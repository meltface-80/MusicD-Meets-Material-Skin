package Slim::Utils::Log;
# A stand-in for Lyrion's log in the tests: every line kept in @LINES ([level, text]), nothing printed.
use strict;
our @LINES;
our @EXPORT = qw(logger);
use Exporter 'import';
my $one = bless {}, __PACKAGE__;
sub logger { $one }
sub info { push @LINES, ['info', $_[1]] }
sub warn { push @LINES, ['warn', $_[1]] }
sub error { push @LINES, ['error', $_[1]] }
sub debug { }
sub is_debug { 0 }
sub is_info { 1 }
1;
