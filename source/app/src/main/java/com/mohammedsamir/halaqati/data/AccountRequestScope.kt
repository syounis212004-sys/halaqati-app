package com.mohammedsamir.halaqati.data

import java.util.concurrent.CancellationException

/** Binds a synchronous outbox operation to its captured account, not the later active login. */
internal class AccountRequestScope {
    private val expected = ThreadLocal<String>()

    fun requireOwner(owner: String?) {
        val bound = expected.get() ?: return
        if (bound != owner) throw CancellationException("Sync account changed")
    }

    fun <T> withOwner(owner: String, block: () -> T): T {
        require(owner.isNotBlank())
        requireOwner(owner)
        val previous = expected.get()
        expected.set(owner)
        return try { block() } finally {
            if (previous == null) expected.remove() else expected.set(previous)
        }
    }
}
