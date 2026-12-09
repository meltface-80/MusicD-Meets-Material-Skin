#!/usr/bin/perl
# A phone's player id (Phones::macFor): the same examples as the app's PhoneIdTest (android/core), so the plugin and the
# app always name a phone's player alike — and never as Mallard's (02:6d).
use strict;
use warnings;
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;
require Plugins::MaterialSkin::Away::Phones;
my $P = 'Plugins::MaterialSkin::Away::Phones';
is($P->can('macFor')->('abcd-1234'), '02:4d:80:56:78:9c', 'abcd-1234');
is($P->can('macFor')->('9f8e7d6c5b4a3210'), '02:4d:18:dc:23:3f', '9f8e7d6c5b4a3210');
is($P->can('macFor')->('pixel_8.pro'), '02:4d:11:dd:61:0c', 'pixel_8.pro');
ok($P->can('isPhonePlayer')->('02:4D:11:dd:61:0c'), 'a phone of ours');
ok(!$P->can('isPhonePlayer')->('02:6d:11:dd:61:0c'), "Mallard's phone: not ours");
done_testing;
