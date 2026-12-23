#!/usr/bin/env bash

# Simple script to create a tarball of a git repo that only contains the desired branch and tags.
# Run by providing a branch, or a tag with --tag.
# For example: bash contrib/repo-manual-mirror.sh 7.34.0

# Check if a branch or tag is provided.
if [ "$1" = "--tag" ]; then
  if [ -z "$2" ]; then
    echo "Usage: bash $0 <branch-to-mirror> | bash $0 --tag <tag-to-mirror>"
    exit 1
  fi
  REF_TO_MIRROR="refs/tags/$2"
  ARCHIVE_REF=$2
  KEEP_TAGS=false
elif [ -n "$1" ]; then
  REF_TO_MIRROR="refs/heads/$1"
  ARCHIVE_REF=$1
  KEEP_TAGS=true
else
  echo "Usage: bash $0 <branch-to-mirror> | bash $0 --tag <tag-to-mirror>"
  exit 1
fi

# got to tmp location
cd /tmp/ || exit

# clone emissary
git clone -v --mirror git@github.com:NationalSecurityAgency/emissary.git
cd emissary.git || exit

# Include the exact requested ref revision in the archive name.
REF_SHORT_HASH=$(git rev-parse --short "$REF_TO_MIRROR") || exit

# Filter out refs that are not the requested branch and tags, or requested tag.
while IFS= read -r ref; do
  if [[ "$ref" == "$REF_TO_MIRROR" || ( "$KEEP_TAGS" == true && "$ref" == refs/tags/* ) ]]; then
    continue
  fi
  git update-ref -d "$ref" || exit $?
done < <(git for-each-ref --format='%(refname)')
cd ..

# tar it up
ARCHIVE_REF=${ARCHIVE_REF//\//~}
tar -czvf emissary.tgz."${ARCHIVE_REF}"."${REF_SHORT_HASH}" emissary.git || exit $?

# clean up cloned repo
rm -rf emissary.git
