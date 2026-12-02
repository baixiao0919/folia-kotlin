package dev.folia.player.di

import javax.inject.Qualifier

/** 进程级协程作用域：只给"活得和 App 一样久"的对象用（如 ToneSession）。 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
