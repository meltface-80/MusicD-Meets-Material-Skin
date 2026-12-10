package Plugins::MaterialSkin::Actions;

# PLUGINS' CUSTOM ACTIONS, as upstream Material has them since 6.4.6 (registerCustomAction) and 6.4.8 (an empty section),
# which this 6.4.2-based Material lacked: a plugin hands Material entries for its context menus instead of writing the
# user's prefs/material-skin/actions.json, e.g. Listen Later's "Add to Listen Later" and "Add to Wish List" on a Qobuz
# album (section online-album) and an empty listenlater-album so its own list doesn't offer them.
#   Plugins::MaterialSkin::Plugin::registerCustomAction($section, $action?)   (upstream's name, kept for plugins)
#   ["material-skin", "plugin-actions"] → {actions: JSON of {section: [action, …]}}, nothing when none is registered
# The page fetches that once at start (customactions.js) and merges it with actions.json, the file first.
#   init(), register($section, $action?), actions()

use strict;
use JSON::XS ();
use Slim::Utils::Log;

my $log = logger('plugin.material-skin');
my %SECTIONS;   # section → [action, …]
my $JSON = JSON::XS->new->canonical;   # characters, as the page's JSON.parse wants (upstream: decode_utf8(encode_json))

sub init {
	no warnings qw(once redefine);
	*Plugins::MaterialSkin::Plugin::registerCustomAction = \&register;
	Slim::Control::Request::addDispatch(['material-skin', 'plugin-actions'], [0, 1, 0, \&_query]);
}

# [section] gets [action]. No action: the section is declared, empty, which hides the generic online-* actions on that
# app's own items (upstream #1257). Registering is a push, as upstream's: the plugin registers each entry once.
sub register {
	my ($section, $action) = @_;
	return unless defined $section && length $section;
	$log->is_debug && $log->debug("Registering " . (defined $action ? Data::Dump::dump($action) : 'empty section') . " for $section section");
	push @{ $SECTIONS{$section} ||= [] }, (defined $action ? $action : ());
}

# All of it as the page reads it, or undef when no plugin registered anything.
sub actions {
	return undef unless %SECTIONS;
	return $JSON->encode(\%SECTIONS);
}

sub _query {
	my $request = shift;
	my $json = actions();
	$request->addResult('actions', $json) if defined $json;
	$request->setStatusDone();
}

1;
