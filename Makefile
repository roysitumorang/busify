# Everything needs JDK 25 and Maven 3.9
.PHONY: build test test-api run keys migration migration-status routes

build:
	mvn -q -B package

# the unit tests: no database, no Kafka, a few seconds
test:
	mvn -q -B test

# the API tests: need TEST_DB_URL (emptied!) and TEST_KAFKA_BROKERS, see docs/TESTING.md
test-api:
	mvn -q -B test -Dtest.groups=api

# a small heap is enough, and keeps the server at about 230 MB under load (docs/LOAD_TEST.md)
JAVA_OPTIONS ?= -XX:+UseSerialGC -Xmx128m

run: build
	java $(JAVA_OPTIONS) -jar target/busify.jar run

# prints RSA_PRIVATE_KEY and RSA_PUBLIC_KEY for .env
keys:
	@java -jar target/busify.jar keys

# make migration name=add_language_to_users
migration:
	@java -jar target/busify.jar migration new "$(name)"

migration-status:
	@java -jar target/busify.jar migration status

routes:
	@java -jar target/busify.jar routes
