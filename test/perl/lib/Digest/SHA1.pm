package Digest::SHA1;
# Lyrion bundles Digest::SHA1; the tests' perl may not. The same digests, from core Digest::SHA.
use strict;
use Digest::SHA ();
our @EXPORT_OK = qw(sha1 sha1_hex);
use Exporter 'import';
sub sha1 { Digest::SHA::sha1(@_) }
sub sha1_hex { Digest::SHA::sha1_hex(@_) }
sub new { Digest::SHA->new(1) }
1;
