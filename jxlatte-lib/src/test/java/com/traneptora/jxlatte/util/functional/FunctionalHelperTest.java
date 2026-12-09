package com.traneptora.jxlatte.util.functional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

class FunctionalHelperTest
{

    @Test
    void constantSupplier()
    {
        Supplier<Integer> s = FunctionalHelper.constant(String::length, "abcd");
        assertEquals(4, s.get());
        assertEquals(4, s.get());
    }

    @Test
    void joinFuturesPreservesOrder()
    {
        CompletableFuture<String> a = CompletableFuture.completedFuture("a");
        CompletableFuture<String> b = CompletableFuture.completedFuture("b");
        String[] out = FunctionalHelper.join(String[]::new, a, b);
        assertArrayEquals(new String[] {"a", "b"}, out);
        assertEquals("a", FunctionalHelper.join(a));
    }

    @Test
    void sneakyThrowUnwrapsCompletionException()
    {
        CompletionException wrapped = new CompletionException(new IllegalStateException("boom"));
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
            () -> FunctionalHelper.sneakyThrow(wrapped));
        assertEquals("boom", thrown.getMessage());
    }

    @Test
    void joinPropagatesCause()
    {
        CompletableFuture<String> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalArgumentException("nope"));
        assertThrows(IllegalArgumentException.class, () -> FunctionalHelper.join(failed));
    }
}
