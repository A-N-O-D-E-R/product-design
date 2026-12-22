package com.anode.designer.publishing;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 409 with what the confirmation needs: who edited, when, the version, and links to the page and the comparison. */
@RestControllerAdvice
public class EditedInConfluenceHandler {

    @ExceptionHandler(EditedInConfluenceException.class)
    public ProblemDetail edited(EditedInConfluenceException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setProperty("editedInConfluence", true);
        problem.setProperty("editedBy", e.editedBy());
        problem.setProperty("editedAt", e.editedAt());
        problem.setProperty("version", e.version());
        problem.setProperty("pageUrl", e.pageUrl());
        problem.setProperty("compareUrl", e.compareUrl());
        return problem;
    }
}
