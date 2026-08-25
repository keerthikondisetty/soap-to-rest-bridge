SHELL := /usr/bin/env bash
.SHELLFLAGS := -eu -o pipefail -c
.DEFAULT_GOAL := help

APP_PORT ?= 8084

MVN_LOCAL := $(shell command -v mvn 2>/dev/null)
ifeq ($(MVN_LOCAL),)
  MVN := docker run --rm -v "$(CURDIR)":/w -w /w -v m2-cache:/root/.m2 \
	maven:3.9-eclipse-temurin-21 mvn
else
  MVN := mvn
endif

.PHONY: help
help: ## Show this help
	@grep -hE '^[a-zA-Z_.-]+:.*?## ' $(MAKEFILE_LIST) \
		| awk 'BEGIN {FS = ":.*?## "}; {printf "  \033[36m%-8s\033[0m %s\n", $$1, $$2}'

.PHONY: test
test: ## Run the tests
	@$(MVN) -B test

.PHONY: verify
verify: ## Compile and run everything
	@$(MVN) -B verify

.PHONY: run
run: ## Start it
	@docker compose up -d --build
	@for i in $$(seq 1 60); do \
		curl -sf localhost:$(APP_PORT)/actuator/health >/dev/null 2>&1 && \
			{ echo "ready on http://localhost:$(APP_PORT)"; exit 0; }; \
		sleep 2; \
	done; \
	echo "the application never became ready" >&2; docker compose logs app | tail -30; exit 1

.PHONY: wsdl
wsdl: ## Print the generated WSDL
	@curl -s localhost:$(APP_PORT)/ws/inventory.wsdl | head -40

.PHONY: demo
demo: ## Four vendor failures, four status codes
	@./scripts/demo.sh

.PHONY: down
down: ## Stop it
	@docker compose down

.PHONY: clean
clean:
	@rm -rf target
	@echo clean
