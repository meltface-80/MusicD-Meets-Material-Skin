#!/usr/bin/perl
# Plugins' custom actions (Actions.pm), as upstream Material 6.4.6/6.4.8 has them: registerCustomAction under Material's
# Plugin namespace, entries kept per section in order, a section declared empty with no action, and the
# ["material-skin","plugin-actions"] query answering the page's JSON (characters, not bytes), or nothing at all.
use strict;
use warnings;
use utf8;
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;
use JSON::XS ();

# Lyrion's dispatch table, and a request that keeps its results.
package Slim::Control::Request {
	our @DISPATCH;
	sub addDispatch { push @DISPATCH, [@_] }
	sub new { bless { results => {}, done => 0 }, shift }
	sub addResult { $_[0]{results}{ $_[1] } = $_[2] }
	sub setStatusDone { $_[0]{done} = 1 }
}

require Plugins::MaterialSkin::Actions;
my $query = sub { my $r = Slim::Control::Request->new; $Slim::Control::Request::DISPATCH[0][1][3]->($r); $r };

ok(!Plugins::MaterialSkin::Plugin->can('registerCustomAction'), 'nothing registered before init');
Plugins::MaterialSkin::Actions::init();
my $register = Plugins::MaterialSkin::Plugin->can('registerCustomAction');
ok($register, "plugins find registerCustomAction where upstream's is (Plugins::MaterialSkin::Plugin)");
is_deeply($Slim::Control::Request::DISPATCH[0][0], ['material-skin', 'plugin-actions'], 'the query has its own dispatch');

my $r = $query->();
ok($r->{done}, 'the query answers with none registered');
ok(!exists $r->{results}{actions}, 'and gives no actions (the page then keeps actions.json alone)');

my $add = { title => 'Add to Listen Later', icon => 'playlist_add', lmscommand => ['listenlater', 'addctx', 'name:$ALBUMNAME'] };
my $wish = { title => 'Add to Wish List', svg => 'cart', lmscommand => ['listenlater', 'addctx', 'list:wish'] };
$register->('online-album', $add);
$register->('online-album', $wish);
$register->('listenlater-album');
$register->('Ünïcode-album', { title => 'Écouter plus tard' });
$register->(undef, $add);
$register->('', $add);

my $json = Plugins::MaterialSkin::Actions::actions();
ok(utf8::is_utf8($json) || $json !~ /[^\x00-\x7f]/, 'the JSON is characters');
my $got = JSON::XS->new->decode($json);
is_deeply($got->{'online-album'}, [$add, $wish], 'entries kept per section, in the order registered');
is_deeply($got->{'listenlater-album'}, [], 'a section with no action is declared empty (it hides the generic actions)');
is($got->{'Ünïcode-album'}[0]{title}, 'Écouter plus tard', 'non-ASCII titles survive');
is_deeply([sort keys %$got], [sort 'online-album', 'listenlater-album', 'Ünïcode-album'], 'no section without a name');

$register->('listenlater-album');
is_deeply(JSON::XS->new->decode(Plugins::MaterialSkin::Actions::actions())->{'listenlater-album'}, [], 'declaring it again leaves it empty');

$r = $query->();
ok($r->{done}, 'the query answers');
is_deeply(JSON::XS->new->decode($r->{results}{actions}), JSON::XS->new->decode(Plugins::MaterialSkin::Actions::actions()),
	'with everything registered');

done_testing();
