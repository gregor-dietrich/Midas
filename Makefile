PROJECT      := midas2
JAVA_VERSION := 25
MODULES      := midas-api midas-gui
FRONTEND_DIR := midas-gui
DEVKIT := $(shell ./devkitw path)
ifeq ($(DEVKIT),)
$(error devkitw failed; see its message above)
endif
include .devkit/make/common.mk
include .devkit/make/java-maven.mk

.PHONY: build check-base-images dev-api dev-gui openapi password regen-lockfile release test-scripts

build: check ## mvn package, docker buildx (ONLY=<module> limits it to one)
	@scripts/build.sh

dev-api: ## start Midas API in Quarkus dev mode (port 8080)
	@scripts/dev.sh api

dev-gui: ## start Midas GUI in Quarkus dev mode (port 8081)
	@scripts/dev.sh gui

openapi: ## regenerate the committed OpenAPI contract snapshot
	@scripts/openapi.sh

password: ## bcrypt-hash a password, read from a prompt or stdin (demo data, break-glass reset)
	@scripts/password.sh api

regen-lockfile: ## recreate the frontend package.json, pnpm-lock.yaml and pnpm-workspace.yaml at the pinned Vaadin version
	@scripts/regen-lockfile.sh

release: ## pull from origin/main, test, make tag, and buildx-push multi-platform images
	@scripts/release.sh

# The script tests need no Maven or network access, so they run before the Java tests.
# Each module is named, not discovered: discovery passes with no tests found on Python 3.11.
SCRIPT_TESTS := $(sort $(wildcard scripts/tests/test_*.py))
test: test-scripts
test-scripts: ## run the Python tests of the scripts
	$(if $(SCRIPT_TESTS),,$(error no scripts/tests/test_*.py to run))
	@python3 -B -m unittest -v $(SCRIPT_TESTS)

check-base-images: ## check the Temurin bases' JAVA_VERSION and trusted roots (needs Docker with buildx, keytool, network)
	@python3 -B scripts/check_base_images.py
