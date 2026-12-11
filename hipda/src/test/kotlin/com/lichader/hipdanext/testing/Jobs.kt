package com.lichader.hipdanext.testing

import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Waits up to [seconds] for this background job to finish, such as a write the database does in the background. */
fun Job.joinBlocking(seconds: Long = 5) = runBlocking { withTimeout(seconds * 1000) { join() } }
