package com.cuberchat.messenger.di

import javax.inject.Qualifier

/** A process-wide [kotlinx.coroutines.CoroutineScope] for work that must outlive a screen. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
