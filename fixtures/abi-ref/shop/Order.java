package shop;

import uira.rt.Boundary;

/** `record Order(id: Long, customer: String)`: a real Java record whose canonical constructor rejects null. */
public record Order(long id, String customer) {
    public Order {
        Boundary.nonNull(customer, "Order.customer");
    }
}
