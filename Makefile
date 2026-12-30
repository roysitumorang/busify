# Everything needs JDK 25 and Maven 3.9
.PHONY: build test test-api run keys migration migration-down migration-status routes

# clean, because a renamed or deleted migration would stay in target
build:
	mvn -q -B clean package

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
# creates its two files: .up.sql makes the change, .down.sql undoes it
migration:
	@java -jar target/busify.jar migration new "$(name)"

# make migration-down [count=3]
# undoes the last migration, or the last 3; lists them and asks first
count ?= 1
migration-down:
	@java -jar target/busify.jar migration down $(count)

migration-status:
	@java -jar target/busify.jar migration status

routes:
	@java -jar target/busify.jar routes
