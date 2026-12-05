package com.dayline.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.Description
import org.junit.runners.model.Statement

class MainDispatcherRuleTest {
    private class Vm : ViewModel()

    private fun MainDispatcherRule.run(body: () -> Unit) {
        val statement =
            object : Statement() {
                override fun evaluate() = body()
            }
        apply(statement, Description.EMPTY).evaluate()
    }

    @Test
    fun aTrackedViewModelsWorkIsCancelledAndFinishedBeforeMainIsReset() {
        val rule = MainDispatcherRule()
        val vm = Vm()
        rule.run {
            rule.track(vm)
            // Work still on another thread when the test body ends, which would then resume on Main.
            vm.viewModelScope.launch {
                withContext(Dispatchers.IO) { delay(2_000) }
            }
        }
        val job = vm.viewModelScope.coroutineContext.job
        assertTrue("the scope was not cancelled", job.isCancelled)
        assertTrue("the scope's work was still running after the rule finished", job.isCompleted)
    }

    @Test
    fun stoppingTheViewModelsEarlyLetsATestCloseWhatTheyUseBeforeTheRuleFinishes() {
        val rule = MainDispatcherRule()
        val vm = Vm()
        rule.run {
            rule.track(vm)
            vm.viewModelScope.launch { withContext(Dispatchers.IO) { delay(2_000) } }
            rule.stopViewModels()
            val job = vm.viewModelScope.coroutineContext.job
            assertTrue("the scope was still working after stopViewModels", job.isCompleted)
        }
    }
}
