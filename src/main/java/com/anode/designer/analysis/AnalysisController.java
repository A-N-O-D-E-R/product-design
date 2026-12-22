package com.anode.designer.analysis;

import java.util.List;

import com.anode.designer.security.Users;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AnalysisController {

    private final AnalysisService analyses;
    private final Users users;

    public AnalysisController(AnalysisService analyses, Users users) {
        this.analyses = analyses;
        this.users = users;
    }

    @GetMapping("/api/analyses")
    public List<AnalysisViews.Summary> list() {
        return analyses.list();
    }

    @PostMapping("/api/analyses")
    @ResponseStatus(HttpStatus.CREATED)
    public AnalysisViews.Detail analyse(@RequestBody AnalysisViews.Input input) {
        return analyses.analyse(users.current(), input);
    }

    @GetMapping("/api/analyses/{id}")
    public AnalysisViews.Detail get(@PathVariable long id) {
        return analyses.get(id);
    }

    @DeleteMapping("/api/analyses/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        analyses.delete(id);
    }

    @PutMapping("/api/contradictions/{id}/ruling")
    public AnalysisViews.ContradictionView rule(@PathVariable long id, @RequestBody AnalysisViews.RulingInput input) {
        return analyses.rule(users.current(), id, input);
    }

    @PostMapping("/api/contradictions/{id}/comment")
    public AnalysisViews.ContradictionView comment(@PathVariable long id) {
        return analyses.comment(users.current(), id);
    }
}
