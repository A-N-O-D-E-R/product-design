package com.anode.designer.security;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Two users changed the same project at once (@Version): 409, the UI reloads. */
@RestControllerAdvice
public class ConcurrentChangeHandler {

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail concurrent() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Le projet vient d'être modifié par quelqu'un d'autre : rechargez la page");
    }
}
