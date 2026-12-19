package koikoi.core.repository;

import java.util.function.Supplier;

/** 在一個交易中執行；丟出例外時全部復原。讓 {@code core} 不需要知道 Spring。 */
public interface TransactionRunner {
    <T> T inTransaction(Supplier<T> work);

    default void inTransaction(Runnable work) {
        inTransaction(() -> {
            work.run();
            return null;
        });
    }
}
