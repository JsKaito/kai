package com.kai.config.core

/** Grey hint text shown in an empty text option of the config screen, like "1M". */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FIELD)
annotation class Placeholder(val text: String)
