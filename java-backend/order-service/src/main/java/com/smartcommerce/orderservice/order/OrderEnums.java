package com.smartcommerce.orderservice.order;

/** Enum values mirror the CHECK constraints in V1__init_commerce_schema.sql. */
public final class OrderEnums {

    private OrderEnums() {
    }

    public enum OrderStatus {
        PENDING, PAID, SHIPPED, DELIVERED, CANCELLED, REFUNDED, PARTIALLY_REFUNDED;

        /** Shipped or later: cancellation is no longer possible (CANCELLATION_POLICY). */
        public boolean isPastCancellation() {
            return this == SHIPPED || this == DELIVERED || isClosed();
        }

        public boolean isClosed() {
            return this == CANCELLED || this == REFUNDED || this == PARTIALLY_REFUNDED;
        }
    }

    public enum PaymentMethod { CARD, UPI, NETBANKING, WALLET, COD }

    public enum PaymentStatus { PENDING, CAPTURED, FAILED, REFUNDED, PARTIALLY_REFUNDED }

    public enum ShipmentStatus { PENDING, IN_TRANSIT, DELAYED, OUT_FOR_DELIVERY, DELIVERED, LOST, RETURNED }
}
