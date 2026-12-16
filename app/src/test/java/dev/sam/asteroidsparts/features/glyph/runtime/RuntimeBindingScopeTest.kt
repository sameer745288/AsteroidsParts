package dev.sam.asteroidsparts.features.glyph.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import org.junit.Test

class RuntimeBindingScopeTest {
    @Test fun lastUnbindCancelsOldScopeAndAllowsFreshBinding() {
        val binding = RuntimeBindingScope { CoroutineScope(SupervisorJob()) }
        val first = checkNotNull(binding.open())
        val child = Job(first.coroutineContext[Job])
        check(binding.open() == null && binding.current === first)
        check(binding.close() && !first.isActive && child.isCancelled)
        check(binding.current == null && !binding.close())
        val next = checkNotNull(binding.open())
        check(next !== first && next.isActive && !first.isActive)
        check(binding.close() && !next.isActive)
    }

    @Test fun teardownBeforeFirstBindDoesNotAllocateScope() {
        var created = 0
        val binding = RuntimeBindingScope { created++; CoroutineScope(SupervisorJob()) }
        check(!binding.close() && created == 0)
        check(binding.open() != null && created == 1)
        check(binding.close())
    }
}
