# Лабораторна робота №4 — Віртуальні потоки та бенчмаркінг продуктивності

**Дисципліна:** Технології розробки на платформі Java
**Тема:** Високопродуктивні сервіси на віртуальних потоках (Virtual Threads & Performance Benchmarking)
**Виконала:** Студентка групи ІС-41 Малик Поліна

## Розрахунок варіанта

Для обчислення варіанту було використано порядковий номер у списку групи: **N = 11**.

```
V = N mod 3 = 11 mod 3 = 2
```

Таким чином отримали **Варіант V = 2** — фінансовий скоринг позичальників (`FinancialScoringEngine`).

## Опис проєкту

Усі класи знаходяться в пакеті `ua.kpi.comsys.vthreads`.

Модель даних — записи `CreditRequest(taxId, requestedAmount, termMonths)`, `RiskScore(agencyName, score, isBlacklisted)`
та `ScoringVerdict(traceId, request, finalScore, approved, processingTimeMs)`.

Метод `ScoringVerdict evaluateRequest(CreditRequest request)`:

1. перевіряє заявку;
2. паралельно опитує 3 агентства (`BureauCreditHistory`, `BankInternalScoring`, `BlacklistRegistry`),
   кожне "відповідає" через `Thread.sleep()` 300–700 мс і повертає `score` від 300 до 850;
3. рахує `finalScore = (score1 + score2 + score3) / 3`, заявка схвалена, якщо `finalScore >= 650`;
   якщо хоча б одне агентство повернуло `isBlacklisted == true` — `finalScore = 0`, `approved = false`;
4. повертає вердикт з `traceId = "TRACE-FIN-" + UUID`.

### Три реалізації

| Клас | Підхід |
|------|--------|
| `ThreadPoolScoringEngine` | `ThreadPoolExecutor` з фіксованою кількістю потоків, `invokeAll` з таймаутом |
| `CompletableFutureScoringEngine` | `supplyAsync` для кожного агентства + `CompletableFuture.allOf()` |
| `VirtualThreadScoringEngine` | `Executors.newVirtualThreadPerTaskExecutor()` у try-with-resources на кожен запит |

Логіка підрахунку балу спільна для всіх трьох (`ScoringPolicy`), відрізняється лише спосіб виконання запитів до агентств.

### Валідація

- `request == null` → `IllegalArgumentException("request cannot be null")`;
- `taxId` не 10 цифр → `IllegalArgumentException("taxId must consist of exactly 10 digits")`;
- `requestedAmount == null` або поза [1000.00, 1000000.00] → `IllegalArgumentException`;
- `termMonths` поза [1, 120] → `IllegalArgumentException("termMonths must be in range [1, 120]")`.

### Обробка збоїв

Агентство з імовірністю 2% кидає `AgencyUnavailableException`. Якщо агентство впало або не відповіло
за таймаут, заявка відхиляється (`approved = false`, `finalScore = 0`), виняток назовні не передається.

### Структура

```
gradle/libs.versions.toml      Version Catalog (JUnit 5)
build.gradle.kts               конфігурація збірки (Java 25)
settings.gradle.kts
gradlew, gradlew.bat, gradle/wrapper/   Gradle Wrapper 9.8.1
src/main/java/ua/kpi/comsys/vthreads/
    CreditRequest.java, RiskScore.java, ScoringVerdict.java   records
    FinancialScoringEngine.java                               інтерфейс сервісу
    ThreadPoolScoringEngine.java
    CompletableFutureScoringEngine.java
    VirtualThreadScoringEngine.java
    CreditAgency.java, SimulatedAgency.java                   агентства
    AgencyUnavailableException.java
    CreditRequestValidator.java, ScoringPolicy.java, AgencyCalls.java
    PerformanceBenchmarkMain.java, LatencyStats.java          бенчмарк
src/test/java/ua/kpi/comsys/vthreads/                         тести
```

## Бенчмарк

`PerformanceBenchmarkMain` для кожного підходу виконує 1 000 запитів для прогріву, а потім 10 000 одночасних
запитів. Виводяться: загальний час, throughput (ops/sec), p50/p95/p99 latency, пік потоків ОС
(`getPeakThreadCount()`) та використання heap.

Розмір пулу за замовчуванням — 100 потоків (з 10 потоками класичні підходи виконуються ~25 хв).

Результати (Java 25, 12 CPU):

| Підхід | Час | Throughput | p50 | p95 | p99 | Потоків ОС | Heap |
|--------|-----|------------|-----|-----|-----|------------|------|
| ThreadPoolExecutor | 150.7 с | 66 ops/s | 75.3 с | 143.2 с | 149.1 с | 208 | 88 MB |
| CompletableFuture | 151.2 с | 66 ops/s | 75.7 с | 143.5 с | 149.5 с | 109 | 27 MB |
| Virtual Threads | 0.86 с | 11 658 ops/s | 0.67 с | 0.74 с | 0.76 с | 23 | 123 MB |

### Висновки

- У ThreadPoolExecutor швидкість обмежена кількістю потоків: потоки весь час чекають на `sleep`,
  тому 100 потоків обробляють лише ~66 запитів за секунду, а решта запитів стоїть у черзі.
- CompletableFuture дає такий самий час, бо агентства все одно блокують потоки пулу.
  Потоків менше, оскільки викликач не блокується.
- Virtual Threads обробили всі 10 000 запитів менш ніж за секунду на 23 потоках ОС —
  час визначається лише найповільнішим агентством.
- Віртуальні потоки використовують трохи більше heap, бо їхні стеки зберігаються в купі.

## Запуск

Потрібен JDK 17+ для запуску Gradle. Код компілюється під Java 25: якщо JDK 25 не встановлений,
Gradle завантажить його автоматично. Gradle встановлювати не треба — використовується wrapper.

```bash
./gradlew build     # збірка + тести
./gradlew test      # лише тести
./gradlew run       # бенчмарк
./gradlew run --args="--pool-size=10"
```

У Windows: `gradlew.bat test`. HTML-звіт тестів: `build/reports/tests/test/index.html`.
