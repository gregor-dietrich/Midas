#!/bin/bash

# Recreates the committed frontend manifest (package.json, pnpm-lock.yaml and pnpm-workspace.yaml) from
# scratch at the pinned Vaadin version, for when the build's frozen-lockfile install refuses a
# package.json, or overrides in pnpm-workspace.yaml, that no longer match the lockfile (e.g. a Vaadin
# bump, an @NpmPackage change).
#
# Why deletion first: Vaadin only updates an existing manifest, and updating keeps stale "overrides"
# entries. pnpm does not read the npm lockfile Vaadin ships, so it resolves every range afresh, under
# the release age below.
#
# Why the three -D flags: vaadin.ci.build=false runs an install that may write the lockfile,
# vaadin.force.production.build=true installs even when Vaadin finds a bundle it could reuse, and
# vaadin.clean.build.frontend.files=false keeps the new files, which the build otherwise deletes.

# Run through make, which exports the variables checked below (devkit's make/common.mk).
cd "${PROJECT_ROOT:?run this through make}" || exit
. "${DEVKIT:?run this through make}/scripts/lib/get_maven.sh"

set -e

# With cleaning off, Vaadin also leaves the .npmrc it writes for pnpm, which is not committed: refuse to
# remove one it did not write, and remove its own on every exit, a failed build included.
npmrc="${FRONTEND_DIR:?run this through make}/.npmrc"
if [ -e "$npmrc" ] || [ -L "$npmrc" ]; then
    echo "ERROR: $npmrc exists (yours, or left by an earlier build). Move it away: this script removes Vaadin's." >&2
    exit 1
fi
finished=
cleanup() {
    rm -f "$npmrc"
    [ "$finished" ] || echo "The manifest may be incomplete. To get the committed files back:" \
        "git restore $FRONTEND_DIR/package.json $FRONTEND_DIR/pnpm-lock.yaml $FRONTEND_DIR/pnpm-workspace.yaml" >&2
}
trap cleanup EXIT

REVISION=${REVISION:-1.0.0-SNAPSHOT}

echo "Regenerating package.json, pnpm-lock.yaml and pnpm-workspace.yaml in $FRONTEND_DIR..."

# Vaadin can skip the install while node_modules exists, whatever the lockfile says.
rm -f "$FRONTEND_DIR/package.json" "$FRONTEND_DIR/pnpm-lock.yaml"
rm -rf "$FRONTEND_DIR/node_modules"

# pnpm resolves no version published less than a day (1440 minutes) ago, except @vaadin/*, whose versions
# Vaadin's overrides and devkit's frontend pin check hold to the release's. Vaadin keeps both settings and
# adds its overrides.
cat > "$FRONTEND_DIR/pnpm-workspace.yaml" <<'YAML'
minimumReleaseAge: 1440
minimumReleaseAgeExclude:
  - "@vaadin/*"
YAML

"${MVN_CMD}" -q clean compile -pl "$FRONTEND_DIR" -Pproduction -Drevision="${REVISION}" -Dvaadin.ci.build=false \
    -Dvaadin.force.production.build=true -Dvaadin.clean.build.frontend.files=false

for manifest in package.json pnpm-lock.yaml; do
    if [ ! -f "$FRONTEND_DIR/$manifest" ]; then
        echo "ERROR: frontend manifest was not generated: $FRONTEND_DIR/$manifest is missing." >&2
        exit 1
    fi
done

finished=yes
echo "Frontend manifest regenerated. Run 'make lint' and review the diff before committing."
