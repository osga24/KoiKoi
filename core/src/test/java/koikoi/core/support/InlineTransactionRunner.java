package koikoi.core.support;

import java.util.function.Supplier;

import koikoi.core.repository.TransactionRunner;

/** 直接執行，不做復原。 */
public class InlineTransactionRunner implements TransactionRunner {
    @Override
    public <T> T inTransaction(Supplier<T> work) {
        return work.get();
    }
}
