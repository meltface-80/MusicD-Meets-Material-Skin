package Plugins::MaterialSkin::Away::OggGain;

# AN OGG OPUS FILE'S HEADER GAIN, RAISED (Mallard's Opus.pm RAISE step, the owner's item 178, made a module so the opus
# helper runs it and a test can hold it). The track is turned down HEADROOM_DB before it is resampled, so a peak between
# samples isn't cut off; the Opus file's own header gain (OpusHead output gain, Q7.8 dB, which every Opus decoder
# applies) says +HEADROOM_DB back, so it plays at its own level with its peaks whole. Only the first Ogg page (OpusHead
# alone) changes: its gain, then its CRC again. Anything that isn't Ogg Opus passes untouched. Pure Perl, no Lyrion.
#   raiser($q78)   a sub that takes the stream's bytes in chunks and gives back what to write (the first page held
#                  until it is whole); ->(undef) at the end gives what is left
#   crc($bytes)    Ogg's CRC-32 (polynomial 0x04c11db7, no reflection)

use strict;

my @T = map { my $r = $_ << 24; for (1 .. 8) { $r = ($r & 0x80000000) ? ((($r << 1) ^ 0x04c11db7) & 0xffffffff) : (($r << 1) & 0xffffffff) } $r } 0 .. 255;

sub crc {
	my $c = 0;
	$c = ((($c << 8) & 0xffffffff) ^ $T[(($c >> 24) ^ ord $_) & 255]) for split //, shift;
	return $c;
}

# The first page, raised by [q] (Q7.8): its header (27 bytes), segment table and body; undef while it isn't all here.
sub _page {
	my ($buf, $q) = @_;
	return undef if length($$buf) < 27;
	my $nseg = ord substr($$buf, 26, 1);
	return undef if length($$buf) < 27 + $nseg;
	my $len = 0; $len += ord for split //, substr($$buf, 27, $nseg);
	my $end = 27 + $nseg + $len;
	return undef if length($$buf) < $end;
	my $p = substr($$buf, 0, $end);
	substr($$buf, 0, $end) = '';
	my $body = 27 + $nseg;
	return $p unless substr($p, 0, 4) eq 'OggS' && $len >= 19 && substr($p, $body, 8) eq 'OpusHead';
	my $g = unpack('v', substr($p, $body + 16, 2));
	$g -= 65536 if $g >= 32768;
	$g += $q;
	$g = 32767 if $g > 32767;
	$g = -32768 if $g < -32768;
	substr($p, $body + 16, 2) = pack('v', $g & 65535);
	substr($p, 22, 4) = "\0\0\0\0";
	substr($p, 22, 4) = pack('V', crc($p));
	return $p;
}

sub raiser {
	my $q = int(shift || 0);
	my ($buf, $first) = ('', 1);
	return sub {
		my $chunk = shift;
		if (!defined $chunk) { my $rest = $buf; $buf = ''; return $rest }   # the end: whatever is left, as it is
		return $chunk unless $first;
		$buf .= $chunk;
		my $p = _page(\$buf, $q);
		return '' unless defined $p;
		$first = 0;
		my $rest = $buf; $buf = '';
		return $p . $rest;
	};
}

1;
