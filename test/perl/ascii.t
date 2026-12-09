#!/usr/bin/perl
# Words the plugin's code says (its log lines, its answers) are plain ASCII: the modules are read as bytes (no "use utf8"),
# and Lyrion's log encodes what it is given again, so an arrow or a dash written in the code came out as "â" in Lyrion's
# log (seen in a real Lyrion, 9 Dec). Comments may say what they like; a wide character the code means is written
# as an escape ("\x{2014}"), which Perl and JSON::XS carry as one character.
use strict;
use warnings;
use FindBin;
use Test::More;

my $root = "$FindBin::Bin/../../MaterialSkin";
my @files = ("$root/Away.pm", glob("$root/Away/*.pm"), glob("$root/Away/Helpers/*.pl"));
ok(@files > 20, 'the plugin\'s own modules and helpers');
for my $f (@files) {
	open(my $fh, '<', $f) or die "$f: $!";
	my @bad;
	while (my $l = <$fh>) {
		next unless $l =~ /[^\x00-\x7F]/;
		(my $code = $l) =~ s/(?:^|\s)#.*$//;   # a comment, whole or at the line's end
		push @bad, $. if $code =~ /[^\x00-\x7F]/;
	}
	(my $name = $f) =~ s{^\Q$root\E/}{};
	is("@bad", '', "$name: no non-ASCII outside comments");
}
done_testing;
