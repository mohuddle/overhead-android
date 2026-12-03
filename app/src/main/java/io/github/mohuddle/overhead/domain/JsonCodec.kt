package io.github.mohuddle.overhead.domain

import com.google.gson.Gson

/** Shared Gson — building one per call allocates and re-parses type adapters. */
internal val jsonCodec: Gson = Gson()
