package com.anode.designer.token;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 428 Precondition Required naming the tool, so the UI opens the token pop-up on that section. */
@RestControllerAdvice
public class TokenRequiredHandler {

    @ExceptionHandler(TokenRequiredException.class)
    public ProblemDetail required(TokenRequiredException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.PRECONDITION_REQUIRED, e.getMessage());
        problem.setProperty("tool", e.tool().name());
        return problem;
    }
}
