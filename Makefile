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

regen-lockfile: ## update the frontend lockfile to package.json once npm ci rejects it
	@scripts/regen-lockfile.sh

release: ## pull from origin/main, test, make tag, and buildx-push multi-platform images
	@scripts/release.sh

# The script tests need no Maven or network access, so they run before the Java tests.
test: test-scripts
test-scripts: ## run the Python tests of the scripts
	@python3 -B -m unittest discover -s scripts/tests -v

check-base-images: ## check the Temurin bases' JAVA_VERSION and trusted roots (needs Docker with buildx, keytool, network)
	@python3 -B scripts/check_base_images.py
