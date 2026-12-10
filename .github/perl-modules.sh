#!/usr/bin/env bash
# The Perl modules Lyrion bundles, for the tests' perl (Digest::SHA1 has a stand-in in test/perl/lib).
# Some runner images (ubuntu-26.04 20261207) list only Microsoft's apt repository, not Ubuntu's archive:
# then the packages are not found, so the archive is added for the image's own release and asked again.
set -euo pipefail
PKGS=(libproc-background-perl libjson-xs-perl libhttp-message-perl libhttp-daemon-perl)

found() { apt-cache policy "${PKGS[0]}" | grep -q 'Candidate: [0-9]'; }

sudo apt-get update -q
if ! found; then
  . /etc/os-release
  echo "Ubuntu's archive is not in this image's apt sources; adding it for $VERSION_CODENAME"
  printf '%s\n' 'Types: deb' 'URIs: http://archive.ubuntu.com/ubuntu' \
    "Suites: $VERSION_CODENAME $VERSION_CODENAME-updates" 'Components: main universe' \
    'Signed-By: /usr/share/keyrings/ubuntu-archive-keyring.gpg' |
    sudo tee /etc/apt/sources.list.d/ubuntu-archive.sources >/dev/null
  sudo apt-get update -q
fi
sudo apt-get install -y --no-install-recommends "${PKGS[@]}"
