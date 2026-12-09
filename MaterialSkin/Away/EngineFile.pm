package Plugins::MaterialSkin::Away::EngineFile;

# THE ENGINE'S FILES, CHECKED AND UNPACKED (Engine.pm; Mallard's Engine.pm halves). Hashing and unpacking 8 MB takes
# time Lyrion's thread hasn't got, so these run in the engine helper (Helpers/engine.pl), never in Lyrion itself.
#   digest($file)                  (kind, hex): sha256 where Perl has Digest::SHA, else sha1 (Lyrion bundles only that)
#   matches($file, $sha256, $sha1) 1 when [file]'s digest is the one named for its kind
#   gunzip($gz, $out)              1 or 0; [out] is never left half-written (removed on failure)
#   verify($job), install($job)     the helper's two jobs: (1) or (0, why)

use strict;

sub digest {
	my $file = shift;
	open(my $fh, '<', $file) or return ();
	binmode $fh;
	my ($kind, $d) = eval { require Digest::SHA; ('sha256', Digest::SHA->new(256)) };
	($kind, $d) = ('sha1', do { require Digest::SHA1; Digest::SHA1->new }) unless $d;
	$d->addfile($fh);
	close $fh;
	return ($kind, $d->hexdigest);
}

sub matches { my ($file, $want256, $want1) = @_; my ($k, $h) = digest($file); return defined $h && $h eq ($k eq 'sha256' ? $want256 : $want1) ? 1 : 0 }

# gzip by hand over Compress::Raw::Zlib, as Lyrion's own: never IO::Uncompress.
sub gunzip {
	my ($gz, $out) = @_;
	require Compress::Raw::Zlib;
	my ($in, $o);
	open($in, '<', $gz) or return 0;
	open($o, '>', $out) or return 0;
	binmode $in; binmode $o;
	my ($z, $st) = Compress::Raw::Zlib::Inflate->new(-WindowBits => Compress::Raw::Zlib::WANT_GZIP());
	my $ok = $z ? 1 : 0;
	my $buf;
	while ($ok && read($in, $buf, 65536)) {
		my $outb;
		$st = $z->inflate($buf, $outb);
		print {$o} $outb if defined $outb && length $outb;
		last if $st == Compress::Raw::Zlib::Z_STREAM_END();
		$ok = 0 if $st != Compress::Raw::Zlib::Z_OK();
	}
	$ok = 0 unless defined $st && $st == Compress::Raw::Zlib::Z_STREAM_END();
	close $in; close $o or $ok = 0;
	unlink $out unless $ok;
	return $ok;
}

# The engine already on disk: still the one engine.txt names?
sub verify {
	my $j = shift;
	return (0, 'no engine on disk') unless -f ($j->{bin} // '');
	return matches($j->{bin}, $j->{bin256}, $j->{bin1}) ? (1) : (0, "the engine on disk didn't match the plugin's checksum");
}

# A finished download: its size and checksum, then unpacked to "<bin>.part", checked, made runnable and renamed into
# place (rename is atomic: Tailscale.pm never starts half an engine). The download is removed either way.
sub install {
	my $j = shift;
	my ($gz, $bin) = ($j->{gz} // '', $j->{bin} // '');
	my $fail = sub { unlink $gz, "$bin.part"; return (0, shift) };
	return $fail->('the engine download came back the wrong size') unless -s $gz && -s $gz == ($j->{size} // -1);
	return $fail->("the engine download didn't match the plugin's checksum") unless matches($gz, $j->{gz256}, $j->{gz1});
	return $fail->("the engine download couldn't be unpacked") unless gunzip($gz, "$bin.part");
	return $fail->("the unpacked engine didn't match the plugin's checksum") unless matches("$bin.part", $j->{bin256}, $j->{bin1});
	chmod 0755, "$bin.part";
	rename("$bin.part", $bin) or return $fail->("couldn't keep the engine: $!");
	unlink $gz;
	return (1);
}

1;
