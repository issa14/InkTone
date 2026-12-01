package com.inktone.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Pose [dispatcher] sur `Dispatchers.Main` et ne le rend qu'une fois les ViewModels suivis terminés.
 *
 * La narration et les lectures disque tournent sur `Dispatchers.IO`, hors du planificateur de test :
 * un ViewModel laissé ouvert y était réveillé après `resetMain`, et l'exception faisait échouer le
 * test suivant, d'une autre classe.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderMainDispatcherRule(private val dispatcher: TestDispatcher) : TestWatcher() {

    private val viewModels = mutableListOf<ViewModel>()

    fun <T : ViewModel> track(viewModel: T): T = viewModel.also { viewModels += it }

    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)

    override fun finished(description: Description) {
        try {
            viewModels.forEach { it.viewModelScope.cancel() }
            val deadline = System.nanoTime() + CLOSE_TIMEOUT_NANOS
            viewModels.forEach { viewModel ->
                val job = viewModel.viewModelScope.coroutineContext.job
                // Une coroutine qui revient d'IO doit encore passer par le planificateur pour finir.
                while (!job.isCompleted) {
                    dispatcher.scheduler.runCurrent()
                    check(System.nanoTime() < deadline) { "ViewModel encore actif après ${description.displayName}" }
                    Thread.sleep(1)
                }
            }
        } finally {
            viewModels.clear()
            Dispatchers.resetMain()
        }
    }

    private companion object {
        const val CLOSE_TIMEOUT_NANOS = 5_000_000_000L
    }
}
