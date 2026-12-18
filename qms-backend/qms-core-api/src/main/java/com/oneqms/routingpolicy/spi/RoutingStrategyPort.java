package com.oneqms.routingpolicy.spi;

/**
 * Hexagonal SPI for pluggable queue scheduling & routing strategies (FR-QE-012).
 * Default Release 1 strategy: Priority + Appointment Interleaving + FIFO + Aging.
 */
public interface RoutingStrategyPort {

    String strategyCode();
}
