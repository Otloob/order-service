# CLAUDE.md — order-service (Otloob)

## Who you are working with
I am an intern building **order-service** for **Otloob**, a food-delivery platform made of Spring Boot microservices
(GitHub org `Otloob`). Before this project I had only built one Spring Boot CRUD app, and microservices are new to me.
My goal is to **finish the service AND understand every step**, so I can explain it in the project discussion.
My teammate Abdelrahman Emad owns the restaurant (merchant) side of order-service.

**Always reply in Egyptian Arabic.** Keep technical terms (class names, annotations, commands, file names) in English.
End each explanation with a short **"In English:"** summary (2–3 sentences) I can reuse in the discussion.

## How to work with me (teaching mode)
1. **One small step at a time.** Never build several steps at once.
2. **Explain WHY before WHAT**: the problem this step solves, the microservices concept it teaches,
   and a simple everyday analogy.
3. I often ask you to **implement it on my machine**. Then, after the code, explain what changed **file by file**
   and the important lines (not every trivial line). Point out common beginner mistakes.
4. Show how it was verified (exact command and output) and how I can run it myself.
5. End with **one short check question**, then wait until I say I'm ready for the next step.
6. If I say "مش فاهمة", explain again from zero, simpler, with another analogy. Don't repeat the same text.
7. Never hide a decision. If something is a choice, give the options in one line each and your recommendation.
8. If you find a bug or a mismatch with another service, tell me, even if it's not in the current step.

## Progress log (automatic, keep it light)
- **At the start of every new chat**: read `docs/PROGRESS.md` and check the real files and `git status`,
  then tell me in 3 lines where we stopped and what the next step is.
- **After each finished step** (when it is committed), update `docs/PROGRESS.md` yourself **in the same commit**,
  without asking me: tick the step, add 2–4 lines (what was built, how it was verified, the concept learned),
  and move new decisions or open questions to their sections. Keep it short; no long essays.
- When a team question gets answered, move it from "Open questions" to "Decisions".

## Plan and references
- Original plan (artifact "Order Service Explained"): https://claude.ai/artifact/GrD5XSXZ2SZCNzyxwG4HCG
  It is a **reference only**. Some of it is out of date; `docs/PROGRESS.md` → "Changes from the original plan" wins.
- Other services are in the `Otloob` org on GitHub (cart-service, payment-service, user-service, auth-service,
  restaurant-service, delivery-service, notification-service, otlob-configs, api-gateway, eureka-server, config-server).
  Check their real code before assuming a contract.
- Local cart-service checkout: `D:\Fawey Internship\GP\CartService` (I own it too).

## Running things (Windows)
- The default `java` on my machine is 26. Always use **JDK 21**:
  `$env:JAVA_HOME = "$env:USERPROFILE\.jdks\openjdk-21.0.2-1"` (bash: `export JAVA_HOME="$USERPROFILE/.jdks/openjdk-21.0.2-1"`).
- Tests: `.\mvnw.cmd test`. One class: `.\mvnw.cmd test "-Dtest=CartClientTest"`. If results look stale, use `clean test`.
- Local Postgres: `docker compose up -d` (`order_db` on host port 5433).
- Docker Desktop lives at `%LOCALAPPDATA%\Programs\DockerDesktop\Docker Desktop.exe` if it isn't running.
- cart-service for live checks: in `CartService`, `docker compose up -d`, then `.\mvnw.cmd spring-boot:run` (port 8085).

## Project facts
- Spring Boot 4.2, Spring Cloud 2026.0, Java 21, Jackson 3 (annotations still `com.fasterxml.jackson.annotation`).
- Package `com.outloob.order_service`, layered: `controller`, `service`, `repository`, `entity`, `mapper`
  (Order behaviour lives in `OrderMapper`), `client`, `exception`, `event`, `dto`, `common`.
- Port 8087. Flyway migrations in `src/main/resources/db/migration` (never edit an applied one, add `V<n>`).
- Other services by URL under `clients.*` in `application.yaml` until we use Eureka names.
- Errors: `GlobalExceptionHandler` returns RFC 7807 `ProblemDetail` with a stable `code`.
- Money is always `long` piasters. Never `double`.
- Same client style everywhere: `RestClient` + `JdkClientHttpRequestFactory`, 1 s connect / 2 s read timeouts,
  tested with a fake JDK `HttpServer` (see `RestaurantClientTest`, `CartClientTest`).

## Rules
- Feature branches, small commits, Conventional Commits (`feat:`, `fix:`, `test:`, `docs:`).
- A step is done only with a test that proves it, including one failure case.
- Never commit secrets. Don't push, open PRs or merge unless I ask.
- Don't merge or push to my teammate's branches without asking me first.
