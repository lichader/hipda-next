package com.lichader.hipdanext.testing

import org.junit.runners.model.FrameworkMethod
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner

/**
 * The Robolectric runner, failing a test that asked for a real host ([RealHosts]). `AndroidJUnit4` runs the tests
 * with it, as build.gradle sets its `android.junit.runner`.
 */
class GuardedTestRunner(testClass: Class<*>) : RobolectricTestRunner(testClass) {

    override fun methodBlock(method: FrameworkMethod): Statement {
        val test = super.methodBlock(method)
        return object : Statement() {
            override fun evaluate() {
                RealHosts.take() // Any left from before belong to another test; the test task reports them.
                test.evaluate()
                val hosts = RealHosts.take()
                if (hosts.isNotEmpty()) {
                    throw AssertionError(
                        "The test asked for real hosts: ${hosts.distinct().joinToString()}. " +
                            "Serve them from MockWebServer, or turn their loads off.",
                    )
                }
            }
        }
    }
}
