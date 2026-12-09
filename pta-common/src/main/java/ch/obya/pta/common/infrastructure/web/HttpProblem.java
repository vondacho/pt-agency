package ch.obya.pta.common.infrastructure.web;

/**
 * A request refused with an HTTP status and why, answered as a problem document ({@link ProblemDocuments}): what the
 * services threw with zalando's {@code Problem.valueOf(Status, detail)} before Quarkus 4.
 */
public class HttpProblem extends RuntimeException {

    private final int status;

    public HttpProblem(int status, String detail) {
        super(detail);
        this.status = status;
    }

    public int status() {
        return status;
    }

    public static HttpProblem badRequest(String detail) {
        return new HttpProblem(400, detail);
    }

    public static HttpProblem notFound(String detail) {
        return new HttpProblem(404, detail);
    }
}
