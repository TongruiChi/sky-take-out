package com.sky.skytrade;

import com.sky.skytrade.SkyTradeCheckoutService.IntentConflict;
import com.sky.skytrade.SkyTradeCheckoutService.Item;
import com.sky.skytrade.SkyTradeCheckoutService.Result;
import com.sky.skytrade.SkyTradeCheckoutService.StockUnavailable;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "SKY_CHECKOUT_SMOKE", matches = "true")
class SkyTradeCheckoutMySqlTest {
    private static AnnotationConfigApplicationContext context;
    private static SkyTradeCheckoutService checkout;
    private static JdbcTemplate jdbc;

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Config {
        @Bean JdbcTemplate jdbc(DataSource dataSource) { return new JdbcTemplate(dataSource); }
        @Bean DataSourceTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }
    }

    @BeforeAll static void connectToDisposableDatabase() {
        String url = required("SKY_CHECKOUT_URL");
        assertTrue(url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/sky_checkout_test(\\?[A-Za-z0-9=&_-]+)?"),
                "only use the named disposable loopback schema");
        String user = required("SKY_CHECKOUT_USER");
        String password = required("SKY_CHECKOUT_PASSWORD");
        var ds = new DriverManagerDataSource(url, user, password);
        var bootstrap = new JdbcTemplate(ds);
        assertEquals(0, bootstrap.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()", Integer.class));
        var flyway = Flyway.configure().dataSource(ds).baselineOnMigrate(false).cleanDisabled(true).load();
        assertEquals(2, flyway.migrate().migrationsExecuted);
        flyway.validate();

        context = new AnnotationConfigApplicationContext();
        context.registerBean(DataSource.class, () -> ds);
        context.register(Config.class, SkyTradeCheckoutService.class);
        context.refresh();
        jdbc = context.getBean(JdbcTemplate.class);
        checkout = context.getBean(SkyTradeCheckoutService.class);
    }

    @AfterAll static void close() {
        if (context != null) context.close();
    }

    @Test void twentyRequestsCreateOneOrderAndDebitStockOnce() throws Exception {
        stock(1001, 9, "12.50");
        List<Callable<Result>> tasks = IntStream.range(0, 20)
                .<Callable<Result>>mapToObj(i -> () -> checkout.checkout(101, "same-intent", List.of(new Item(1001, 2))))
                .toList();
        List<Result> replies = startTogether(tasks);
        assertEquals(20, replies.size());
        assertEquals(1, replies.stream().map(Result::orderId).distinct().count());
        assertEquals(1, replies.stream().map(Result::total).distinct().count());
        assertEquals(new BigDecimal("25.00"), replies.getFirst().total());
        assertEquals(1, count("SELECT COUNT(*) FROM skytrade_checkout_order WHERE customer_id = 101"));
        assertEquals(1, count("SELECT COUNT(*) FROM skytrade_checkout_line WHERE sku_id = 1001"));
        assertEquals(7, available(1001));
    }

    @Test void replayKeepsSnapshotAndDifferentIntentConflicts() {
        stock(2001, 8, "4.20");
        stock(2002, 9, "2.50");
        var initial = checkout.checkout(201, "replay", List.of(new Item(2002, 1), new Item(2001, 1), new Item(2001, 1)));
        jdbc.update("UPDATE skytrade_inventory SET unit_price = 99.00 WHERE sku_id = 2001");
        var replayed = checkout.checkout(201, "replay", List.of(new Item(2001, 2), new Item(2002, 1)));
        assertEquals(initial, replayed);
        assertEquals(new BigDecimal("10.90"), replayed.total());
        assertThrows(IntentConflict.class,
                () -> checkout.checkout(201, "replay", List.of(new Item(2001, 3), new Item(2002, 1))));
        assertEquals(6, available(2001));
        assertEquals(8, available(2002));
        assertEquals(1, count("SELECT COUNT(*) FROM skytrade_checkout_order WHERE customer_id = 201"));
    }

    @Test void onlyOneCustomerObtainsTheLastStockUnit() throws Exception {
        stock(3001, 1, "8.00");
        List<Boolean> results = startTogether(List.of(
                () -> attemptLastUnit(301),
                () -> attemptLastUnit(302)));
        assertEquals(1, results.stream().filter(Boolean::booleanValue).count());
        assertEquals(0, available(3001));
        assertEquals(1, count("SELECT COUNT(*) FROM skytrade_checkout_order WHERE customer_id IN (301,302)"));
        assertEquals(1, count("SELECT COUNT(*) FROM skytrade_checkout_line WHERE sku_id = 3001"));
    }

    @Test void secondUnavailableSkuRollsBackOrderLinesAndFirstDebit() {
        stock(4001, 5, "10.00");
        stock(4002, 0, "5.00");
        var basket = List.of(new Item(4002, 1), new Item(4001, 2));
        var problem = assertThrows(StockUnavailable.class, () -> checkout.checkout(401, "partial-fail", basket));
        assertEquals(4002, problem.skuId());
        assertEquals(5, available(4001));
        assertEquals(0, count("SELECT COUNT(*) FROM skytrade_checkout_order WHERE customer_id = 401"));
        assertEquals(0, count("SELECT COUNT(*) FROM skytrade_checkout_line WHERE sku_id IN (4001,4002)"));
        jdbc.update("UPDATE skytrade_inventory SET available=2 WHERE sku_id=4002");
        assertEquals(new BigDecimal("25.00"), checkout.checkout(401, "partial-fail", basket).total());
        assertEquals(3, available(4001));
        assertEquals(1, available(4002));
    }

    private static boolean attemptLastUnit(long customer) {
        try {
            checkout.checkout(customer, "reserve-last", List.of(new Item(3001, 1)));
            return true;
        } catch (StockUnavailable e) {
            assertEquals(3001, e.skuId());
            return false;
        }
    }

    private static <T> List<T> startTogether(List<Callable<T>> tasks) throws Exception {
        var pool = Executors.newFixedThreadPool(tasks.size());
        var ready = new CountDownLatch(tasks.size());
        var go = new CountDownLatch(1);
        try {
            List<Future<T>> awaited = new ArrayList<>();
            for (Callable<T> task : tasks) {
                awaited.add(pool.submit(() -> {
                    ready.countDown();
                    if (!go.await(8, TimeUnit.SECONDS)) throw new IllegalStateException("race did not start");
                    return task.call();
                }));
            }
            assertTrue(ready.await(8, TimeUnit.SECONDS), "race workers ready");
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> result : awaited) results.add(result.get(25, TimeUnit.SECONDS));
            return results;
        } finally {
            go.countDown();
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(25, TimeUnit.SECONDS));
        }
    }

    private static int available(long sku) {
        return Objects.requireNonNull(jdbc.queryForObject(
                "SELECT available FROM skytrade_inventory WHERE sku_id = ?", Integer.class, sku));
    }

    private static int count(String sql) {
        return Objects.requireNonNull(jdbc.queryForObject(sql, Integer.class));
    }

    private static void stock(long id, int qty, String price) {
        jdbc.update("INSERT INTO skytrade_inventory(sku_id, available, unit_price) VALUES(?,?,?)",
                id, qty, new BigDecimal(price));
    }

    private static String required(String name) {
        String value = System.getenv(name);
        assertNotNull(value, name + " must be set");
        assertFalse(value.isBlank(), name + " must not be blank");
        return value;
    }
}
