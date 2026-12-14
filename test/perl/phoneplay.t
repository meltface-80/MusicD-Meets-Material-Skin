#!/usr/bin/perl
# Play or pause never lost in a network change (PhonePlay.pm; owner, 14 Dec): the last pause or resume sent the phone is
# sent again to a channel that opens, unless the phone reported since (it acted on it), within REPLAY_S; a stop or a fresh
# track forgets it; resume in place while the channel is down for a moment. And where Phones.pm uses it.
use strict;
use warnings;
use FindBin;
use lib "$FindBin::Bin/lib", "$FindBin::Bin/inc";
use Test::More;

require Plugins::MaterialSkin::Away::PhonePlay;
my $P = 'Plugins::MaterialSkin::Away::PhonePlay';
my ($note, $heard, $due, $recent) = map { $P->can($_) } qw(note heard due recent);

# The owner's test: playing on Wi-Fi, paused, Wi-Fi off, Play pressed before the new channel opened.
my $p = {};
$note->($p, { cmd => 'add', seq => 4, fresh => \1, play => \1 }, 100);
$heard->($p, 100.5);                                   # it started: reported
$note->($p, { cmd => 'pause' }, 200);
$heard->($p, 200.2);                                   # it paused: reported
is($due->($p, 201), undef, 'a pause the phone acted on: not sent again');
$note->($p, { cmd => 'resume' }, 300);                 # down the dead Wi-Fi channel only
is_deeply($due->($p, 306), { cmd => 'resume' }, 'Play while its channel was dead: the resume sent again as the new one opens');
is_deeply($due->($p, 306), { cmd => 'resume' }, '…to each channel that opens until the phone reports');
$heard->($p, 306.4);
is($due->($p, 307), undef, '…then never again');

$p = {};
$note->($p, { cmd => 'resume' }, 300);
is($due->($p, 300 + $P->REPLAY_S + 1), undef, 'one older than REPLAY_S: not sent');
$note->($p, { cmd => 'limit', max => 50 }, 301);
$note->($p, { cmd => 'volume', level => 20 }, 301);
$note->($p, { cmd => 'add', seq => 5, fresh => \0 }, 301);
is_deeply($due->($p, 302), { cmd => 'resume' }, 'its limit, volume and a next track change nothing');
$note->($p, { cmd => 'add', seq => 6, fresh => \1, play => \1 }, 303);
is($due->($p, 304), undef, 'a fresh track supersedes it (it says whether to play)');
$note->($p, { cmd => 'pause' }, 305);
$note->($p, { cmd => 'stop' }, 306);
is($due->($p, 307), undef, 'so does a stop');
$note->($p, { cmd => 'pause' }, 308);
$note->($p, { cmd => 'resume' }, 309);
is_deeply($due->($p, 310), { cmd => 'resume' }, 'the last of pause and resume is the one kept');
is($due->({}, 310), undef, 'nothing sent: nothing to send');

ok($recent->({ seen => 1000 }, 1000 + $P->RECENT_S), 'heard from within RECENT_S: recent');
ok(!$recent->({ seen => 1000 }, 1001 + $P->RECENT_S), '…not after');
ok(!$recent->({}, 1000), '…nor never heard from');

# Where Phones.pm uses it.
my $ph = do { local $/; open(my $fh, '<', "$FindBin::Bin/../../MaterialSkin/Away/Phones.pm") or die $!; <$fh> };
like($ph, qr/sub _tell \{\n\tmy \(\$p, \$ev\) = \@_;\n\tPlugins::MaterialSkin::Away::PhonePlay::note\(\$p, \$ev,/, 'every command told the phone is noted');
like($ph, qr/PhonePlay::due\(\$p, Time::HiRes::time\(\)\)\) \{[^}]*addHTTPResponse\(\$httpClient, \$response, \\\$line/s, 'a channel opening is sent the one due, on that channel');
like($ph, qr/sub report \{.*?PhonePlay::heard\(\$p,.*?\n\}/s, 'a report from the phone is heard');
like($ph, qr/sub resumesInPlace \{.*?%\{ \$p->\{events\} \} \|\| Plugins::MaterialSkin::Away::PhonePlay::recent\(\$p, time\(\)\)/s,
	'resumed in place while its channel is down for a moment');

done_testing();
