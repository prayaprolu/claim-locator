# Claim Location and Repairer Matching Service - common tasks.
# Author: Sai Pranava Rayaprolu
#
#   make test                       run every automated test (all three parts)
#   make run-api / make run-web     run locally (no AWS needed)
#   make sample-data                build the DynamoDB import file from the sample addresses
#   make linz-data LINZ=path.zip    build it from a LINZ NZ Addresses export instead
#   make deploy EMAIL=you@x.com     build everything and deploy to AWS
#   make destroy                    remove everything from AWS

EMAIL ?=
LINZ ?=
JAR := backend/target/claim-locator-lambda.jar
IMPORT := data/addresses-import.csv.gz
# Zones and repairers ship inside the jar, so a change to them must rebuild it too.
JAR_INPUTS := $(shell find backend/src -type f) backend/pom.xml data/service_zones.geojson data/repairers.csv

.PHONY: test lint build run-api run-web sample-data linz-data deploy destroy validate-data

test:
	cd backend && mvn -B -q verify
	cd frontend && npm ci && npm test
	cd infra && npm test

lint:
	cd backend && mvn -B -q spotless:check
	cd frontend && npm ci && npm run lint
	cd infra && npm ci && npm run lint && npm run build

$(JAR): $(JAR_INPUTS)
	cd backend && mvn -B -q package -DskipTests

build: $(JAR)
	cd frontend && npm ci && npm run build
	cd infra && npm ci

run-api: $(JAR)
	cd backend && java -cp target/claim-locator-lambda.jar com.saipranava.claimlocator.local.LocalServer

run-web:
	cd frontend && npm ci && npm run dev

validate-data: $(JAR)
	java -cp $(JAR) com.saipranava.claimlocator.tools.ValidateData data/service_zones.geojson data/repairers.csv

sample-data: $(JAR)
	java -cp $(JAR) com.saipranava.claimlocator.tools.PrepareAddresses data/sample-addresses.csv $(IMPORT)

linz-data: $(JAR)
	@test -n "$(LINZ)" || (echo "Usage: make linz-data LINZ=data/linz/nz-addresses.zip" && exit 1)
	java -cp $(JAR) com.saipranava.claimlocator.tools.PrepareAddresses $(LINZ) $(IMPORT)

deploy: build
	@test -n "$(EMAIL)" || (echo "Usage: make deploy EMAIL=you@example.com" && exit 1)
	@test -f $(IMPORT) || (echo "Run 'make sample-data' or 'make linz-data' first" && exit 1)
	cd infra && npx cdk deploy -c alertEmail=$(EMAIL) --require-approval never

destroy:
	cd infra && npx cdk destroy --force -c alertEmail=$(or $(EMAIL),none@example.com)
