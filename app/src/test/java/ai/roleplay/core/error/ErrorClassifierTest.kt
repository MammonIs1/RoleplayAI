package ai.roleplay.core.error

import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorClassifierTest {
    @Test
    fun classifiesCommonFailures() {
        assertEquals(ErrorClassifier.NET, ErrorClassifier.classify("socket failed: EPERM"))
        assertEquals(ErrorClassifier.NET, ErrorClassifier.classify("Unable to resolve host api.x.com"))
        assertEquals(ErrorClassifier.AUTH, ErrorClassifier.classify("HTTP 401: invalid key"))
        assertEquals(ErrorClassifier.QUOTA, ErrorClassifier.classify("HTTP 429: rate limit exceeded"))
        assertEquals(ErrorClassifier.PARAM, ErrorClassifier.classify("HTTP 400: bad reasoning_effort"))
        assertEquals(ErrorClassifier.SERVER, ErrorClassifier.classify("HTTP 503 upstream"))
        assertEquals(ErrorClassifier.PARSE, ErrorClassifier.classify("did not answer with JSON"))
        assertEquals(ErrorClassifier.CANCEL, ErrorClassifier.classify("Job was Canceled"))
        assertEquals(ErrorClassifier.OTHER, ErrorClassifier.classify(null))
    }
}
