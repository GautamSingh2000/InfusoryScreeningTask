package com.gautam.infusory.features.models.di

import com.gautam.infusory.features.models.data.repository.ModelRepositoryImpl
import com.gautam.infusory.features.models.domain.repository.ModelRepository
import com.gautam.infusory.features.models.domain.usecase.GetModelsUseCase
import com.gautam.infusory.features.models.domain.usecase.LoadModelUseCase
import com.gautam.infusory.features.models.presentation.viewer.ModelViewerViewModel
import kotlinx.coroutines.Dispatchers
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val modelsModule = module {
    // single: one repository for the whole app, so its file cache is shared.
    single<ModelRepository> { ModelRepositoryImpl(assets = get(), ioDispatcher = Dispatchers.IO) }
    factoryOf(::GetModelsUseCase)
    factoryOf(::LoadModelUseCase)
    viewModelOf(::ModelViewerViewModel)
}
