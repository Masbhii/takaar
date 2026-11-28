.PHONY: run test verify format docker-build compose-up compose-down

run:
	./mvnw spring-boot:run

test:
	./mvnw -B test

verify:
	./mvnw -B verify

format:
	./mvnw -B spotless:apply

docker-build:
	docker build -t takar:local .

compose-up:
	docker compose up --build

compose-down:
	docker compose down -v
