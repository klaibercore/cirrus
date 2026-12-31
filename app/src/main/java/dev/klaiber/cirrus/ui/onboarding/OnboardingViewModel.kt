package dev.klaiber.cirrus.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.klaiber.cirrus.data.repository.AgentRepository
import dev.klaiber.cirrus.data.repository.ModelRepository
import dev.klaiber.cirrus.data.repository.SettingsRepository
import dev.klaiber.cirrus.domain.agents.AgentScheduler
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    settings: SettingsRepository,
    models: ModelRepository,
    agents: AgentRepository,
    scheduler: AgentScheduler,
) : ViewModel() {

    val model = OnboardingModel(settings, models, agents, scheduler, viewModelScope)
}
