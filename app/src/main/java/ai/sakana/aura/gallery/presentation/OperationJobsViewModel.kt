package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.data.operation.OperationJob
import ai.sakana.aura.gallery.data.operation.OperationJobStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class OperationJobsViewModel @Inject constructor(store: OperationJobStore) : ViewModel() {
    val jobs: StateFlow<List<OperationJob>> = store.recentJobs
}
