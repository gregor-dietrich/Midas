#!/bin/bash

# Recreates the committed frontend manifest (package.json / package-lock.json) from scratch at the
# pinned Vaadin version, for when the build's npm ci refuses a package.json that no longer matches
# the lockfile (a Vaadin bump, an @NpmPackage change).
#
# Why deletion first: with no lockfile present, Vaadin copies the one it locked for its release and
# npm resolves only what that one lacks (an @NpmPackage of ours). The result follows from the Vaadin
# version, not from what the lockfile held before, and no stale "overrides" entry survives.
#
# A production build with vaadin.ci.build off runs npm install, since npm ci never writes a lockfile.

# Run through make, which exports PROJECT_ROOT and DEVKIT (devkit's make/common.mk).
cd "${PROJECT_ROOT:?run this through make}" || exit
. "${DEVKIT:?run this through make}/scripts/lib/get_maven.sh"

set -e

REVISION=${REVISION:-1.0.0-SNAPSHOT}

echo "Regenerating $FRONTEND_DIR/package.json and $FRONTEND_DIR/package-lock.json..."

# Vaadin skips npm while node_modules or a compatible bundle exists, whatever the lockfile says.
rm -f "$FRONTEND_DIR/package.json" "$FRONTEND_DIR/package-lock.json"
rm -rf "$FRONTEND_DIR/node_modules" "$FRONTEND_DIR/src/main/bundles/prod.bundle"

# npm records no registry URL, whichever registries (global or per scope) the machine configures;
# normalise_lockfile.py below writes the public ones.
npm_config_omit_lockfile_registry_resolved=true "${MVN_CMD}" -q clean compile -pl "$FRONTEND_DIR" -Pproduction \
    -Dvaadin.ci.build=false -Drevision="${REVISION}"

if [ ! -f "$FRONTEND_DIR/package.json" ] || [ ! -f "$FRONTEND_DIR/package-lock.json" ]; then
    echo "ERROR: frontend manifest was not generated." >&2
    exit 1
fi

(cd "$FRONTEND_DIR" && python3 -P -B "$PROJECT_ROOT/scripts/normalise_lockfile.py")

echo "Frontend manifest regenerated. Review the diff before committing."
