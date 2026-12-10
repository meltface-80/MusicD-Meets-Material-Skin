package Plugins::MaterialSkin::Away;

# AWAY-FROM-HOME PLAYBACK FOR MUSICD MATERIAL (the Android app; Mallard's away-from-home feature): the phone as one of
# Lyrion's players (Phones.pm, Relay.pm: bit-perfect, or Opus made by a helper), reached at home or over the owner's
# tailnet (Tailscale.pm, Engine.pm, Listener.pm), and the app's routes (/musicd/api/…: Api.pm). Started and stopped by
# Material's Plugin.pm, each inside an eval: nothing here can stop Material itself from starting.
#   init(), shutdown()

use strict;
use Slim::Utils::Log;
use Plugins::MaterialSkin::Away::Api;
use Plugins::MaterialSkin::Away::Handover;
use Plugins::MaterialSkin::Away::Helper;
use Plugins::MaterialSkin::Away::Listener;
use Plugins::MaterialSkin::Away::PhoneFiles;
use Plugins::MaterialSkin::Away::Phones;
use Plugins::MaterialSkin::Away::ResumeInPlace;
use Plugins::MaterialSkin::Away::Tailscale;
use Plugins::MaterialSkin::Away::VolumeCap;

my $log = Slim::Utils::Log->addLogCategory({ category => 'plugin.musicd-away', defaultLevel => 'INFO', description => 'MusicD Material: away from home' });

sub init {
	_runnable();
	Plugins::MaterialSkin::Away::VolumeCap::init($log);
	Plugins::MaterialSkin::Away::ResumeInPlace::init($log);
	Plugins::MaterialSkin::Away::Phones::init($log);
	Plugins::MaterialSkin::Away::PhoneFiles::init($log);
	Plugins::MaterialSkin::Away::Handover::init($log);
	Plugins::MaterialSkin::Away::Listener::init();
	Plugins::MaterialSkin::Away::Api::init($log);
	Plugins::MaterialSkin::Away::Tailscale::init($log, \&Plugins::MaterialSkin::Away::Listener::port, \@Plugins::MaterialSkin::Away::Listener::PREFIXES);
	$log->info('away from home ready' . (Plugins::MaterialSkin::Away::Helper::available() ? '' : " (no helpers on this system: no Opus, no Tailscale)"));
}

sub shutdown {
	Plugins::MaterialSkin::Away::Tailscale::stop();
	Plugins::MaterialSkin::Away::Helper::stopAll();
}

# The plugin's programs (Bin/<arch>/opusenc, mallarddsp) runnable: an unzip that dropped the execute bit is put right.
# A handful of stats, once.
sub _runnable {
	return if $^O eq 'MSWin32';
	(my $bin = __FILE__) =~ s{Away\.pm$}{Bin};
	opendir(my $dh, $bin) or return;
	for my $arch (grep { !/^\./ && -d "$bin/$_" } readdir $dh) {
		for my $f (map { "$bin/$arch/$_" } qw(opusenc mallarddsp)) { chmod 0755, $f if -f $f && !-x $f }
	}
	closedir $dh;
}

1;
