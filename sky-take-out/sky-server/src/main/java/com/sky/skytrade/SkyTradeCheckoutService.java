package com.sky.skytrade;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** Internal checkout slice. Intentionally not connected to the legacy order endpoint. */
@Service
public class SkyTradeCheckoutService {
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:-]{0,95}");
    private static final int MAX_LINES = 50;
    private static final int MAX_QUANTITY = 99;
    private final JdbcTemplate jdbc;

    public SkyTradeCheckoutService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Item(long skuId, int quantity) {}
    public record Result(long orderId, BigDecimal total) {}
    private record Stored(long id, String hash, BigDecimal total) {}

    public static final class IntentConflict extends RuntimeException {
        public IntentConflict() { super("idempotency key already belongs to a different checkout intent"); }
    }

    public static final class StockUnavailable extends RuntimeException {
        private final long skuId;
        public StockUnavailable(long skuId) {
            super("stock unavailable for SKU " + skuId);
            this.skuId = skuId;
        }
        public long skuId() { return skuId; }
    }

    @Transactional(timeout = 20)
    public Result checkout(long customerId, String idempotencyKey, List<Item> lines) {
        if (customerId <= 0 || idempotencyKey == null || !KEY.matcher(idempotencyKey).matches()) {
            throw new IllegalArgumentException("invalid customer or idempotency key");
        }
        Map<Long, Integer> normalized = normalize(lines);
        String hash = fingerprint(normalized);
        // InnoDB takes an exclusive lock on a conflicting uniqueness key. Do not rely on
        // driver-specific INSERT/UPDATE affected-row counts to decide whether this is a replay.
        jdbc.update("""
                INSERT INTO skytrade_checkout_order (customer_id, idempotency_key, request_hash)
                VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE id = id
                """, customerId, idempotencyKey, hash);
        Stored order = jdbc.queryForObject("""
                SELECT id, request_hash, total
                  FROM skytrade_checkout_order
                 WHERE customer_id = ? AND idempotency_key = ?
                 FOR UPDATE
                """, (rs, row) -> new Stored(rs.getLong("id"), rs.getString("request_hash"),
                rs.getBigDecimal("total")), customerId, idempotencyKey);
        if (order == null) throw new IllegalStateException("checkout row missing");
        if (!order.hash().equals(hash)) throw new IntentConflict();
        if (order.total() != null) return new Result(order.id(), order.total());

        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (var line : normalized.entrySet()) {
            long skuId = line.getKey();
            int qty = line.getValue();
            int changed = jdbc.update("""
                    UPDATE skytrade_inventory
                       SET available = available - ?
                     WHERE sku_id = ? AND active = TRUE AND available >= ?
                    """, qty, skuId, qty);
            if (changed != 1) throw new StockUnavailable(skuId);
            BigDecimal price = jdbc.queryForObject("""
                    SELECT unit_price FROM skytrade_inventory WHERE sku_id = ? FOR UPDATE
                    """, BigDecimal.class, skuId);
            if (price == null) throw new IllegalStateException("inventory price missing");
            jdbc.update("""
                    INSERT INTO skytrade_checkout_line (order_id, sku_id, quantity, unit_price)
                    VALUES (?, ?, ?, ?)
                    """, order.id(), skuId, qty, price);
            total = total.add(price.multiply(BigDecimal.valueOf(qty)));
        }
        if (jdbc.update("UPDATE skytrade_checkout_order SET total = ? WHERE id = ? AND total IS NULL",
                total, order.id()) != 1) throw new IllegalStateException("checkout was not finalized");
        return new Result(order.id(), total);
    }

    private static Map<Long, Integer> normalize(List<Item> lines) {
        if (lines == null || lines.isEmpty() || lines.size() > MAX_LINES) {
            throw new IllegalArgumentException("invalid number of checkout lines");
        }
        Map<Long, Integer> normalized = new TreeMap<>();
        for (Item line : lines) {
            if (line == null || line.skuId() <= 0 || line.quantity() <= 0 || line.quantity() > MAX_QUANTITY) {
                throw new IllegalArgumentException("invalid SKU or quantity");
            }
            int total = normalized.merge(line.skuId(), line.quantity(), Integer::sum);
            if (total > MAX_QUANTITY) throw new IllegalArgumentException("SKU quantity exceeds limit");
        }
        return normalized;
    }

    private static String fingerprint(Map<Long, Integer> items) {
        var input = new StringBuilder("checkout-v1\n");
        items.forEach((sku, quantity) -> input.append(sku).append(':').append(quantity).append('\n'));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing", e);
        }
    }
}
