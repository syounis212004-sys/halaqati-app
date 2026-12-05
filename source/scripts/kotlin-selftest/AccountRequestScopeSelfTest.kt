import com.mohammedsamir.halaqati.data.AccountRequestScope
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.TimeUnit

fun main() {
    val scope = AccountRequestScope()
    val active = AtomicReference("A")
    val selected = CountDownLatch(1)
    val switched = CountDownLatch(1)
    val failure = AtomicReference<Throwable?>()
    val worker = Thread {
        try {
            scope.withOwner("A") {
                scope.requireOwner(active.get())
                selected.countDown()
                check(switched.await(5, TimeUnit.SECONDS))
                check(runCatching { scope.requireOwner(active.get()) }.exceptionOrNull() is CancellationException) { "A's queued work accepted B's session" }
                check(runCatching { scope.requireOwner(null) }.exceptionOrNull() is CancellationException)
                check(runCatching { scope.withOwner("B") {} }.exceptionOrNull() is CancellationException)
            }
            scope.requireOwner("B")
        } catch (t: Throwable) { failure.set(t) }
    }
    worker.start()
    check(selected.await(5, TimeUnit.SECONDS))
    active.set("B")
    scope.withOwner("B") { scope.requireOwner(active.get()) }
    switched.countDown()
    worker.join(5000)
    check(!worker.isAlive)
    failure.get()?.let { throw it }
    check(runCatching { scope.withOwner("A") { error("simulated request failure") } }.isFailure)
    scope.requireOwner("B")
    scope.withOwner("B") { scope.withOwner("B") { scope.requireOwner("B") } }
    check(runCatching { scope.withOwner("") {} }.isFailure)
    println("Account request scope: switch, logout, thread isolation, nested scope and exception cleanup passed")
}
