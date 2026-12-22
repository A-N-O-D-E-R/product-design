package com.anode.designer.framing;

import com.anode.designer.security.Users;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The Framing of a project. Every action answers the whole new state. */
@RestController
@RequestMapping("/api/projects/{projectId}/framing")
public class FramingController {

    private final FramingService framing;
    private final Users users;

    public FramingController(FramingService framing, Users users) {
        this.framing = framing;
        this.users = users;
    }

    @GetMapping
    public FramingView view(@PathVariable long projectId) {
        return framing.view(projectId, users.current());
    }

    @PostMapping("/mapping")
    public FramingView startMapping(@PathVariable long projectId) {
        return framing.startMapping(projectId, users.current());
    }

    @PostMapping("/map/validate")
    public FramingView validateMap(@PathVariable long projectId, @RequestBody FramingView.Keep keep) {
        return framing.validateMap(projectId, users.current(), keep);
    }

    @PostMapping("/map/revise")
    public FramingView reviseMap(@PathVariable long projectId) {
        return framing.revise(projectId, null, users.current());
    }

    @PostMapping("/rounds/{roundId}/answers")
    public FramingView answer(@PathVariable long projectId, @PathVariable long roundId, @RequestBody FramingView.Answers answers) {
        return framing.answer(projectId, roundId, users.current(), answers.answers());
    }

    @PostMapping("/decisions/{decisionId}/claim")
    public FramingView claim(@PathVariable long projectId, @PathVariable long decisionId) {
        return framing.claim(projectId, decisionId, users.current());
    }

    @PostMapping("/decisions/{decisionId}/summary/validate")
    public FramingView validateSummary(@PathVariable long projectId, @PathVariable long decisionId) {
        return framing.validateSummary(projectId, decisionId, users.current());
    }

    @PostMapping("/decisions/{decisionId}/summary/revise")
    public FramingView reviseSummary(@PathVariable long projectId, @PathVariable long decisionId) {
        return framing.revise(projectId, decisionId, users.current());
    }

    @PostMapping("/decisions/{decisionId}/task")
    public FramingView task(@PathVariable long projectId, @PathVariable long decisionId, @RequestBody FramingView.Task task) {
        return framing.task(projectId, decisionId, users.current(), task.outcome());
    }

    @PostMapping("/map-update")
    public FramingView applyMapUpdate(@PathVariable long projectId, @RequestBody FramingView.Keep keep) {
        return framing.applyMapUpdate(projectId, users.current(), keep);
    }

    @PostMapping("/lock/release")
    public FramingView releaseLock(@PathVariable long projectId) {
        return framing.releaseLock(projectId, users.current());
    }

    @PostMapping("/design")
    public FramingView toDesign(@PathVariable long projectId) {
        return framing.toDesign(projectId, users.current());
    }

    @PostMapping("/writing")
    public FramingView toWriting(@PathVariable long projectId) {
        return framing.toWriting(projectId, users.current());
    }

    @PostMapping("/design/product")
    public FramingView startProduct(@PathVariable long projectId) {
        return framing.startProduct(projectId, users.current());
    }

    @PostMapping("/design/surfaces")
    public FramingView proposeSurfaces(@PathVariable long projectId) {
        return framing.proposeSurfaces(projectId, users.current());
    }

    @PostMapping("/design/surfaces/validate")
    public FramingView validateSurfaces(@PathVariable long projectId, @RequestBody FramingView.Keep keep) {
        return framing.validateSurfaces(projectId, users.current(), keep);
    }

    @PostMapping("/design/surfaces/revise")
    public FramingView reviseSurfaces(@PathVariable long projectId) {
        return framing.reviseWriting(projectId, null, FramingRound.Kind.SURFACES, users.current());
    }

    @GetMapping("/design/product.md")
    public ResponseEntity<String> productFile(@PathVariable long projectId) {
        return download(framing.designFile(projectId, Deliverable.Kind.PRODUCT), "PRODUCT.md", "text/markdown");
    }

    @GetMapping("/design/design.md")
    public ResponseEntity<String> designFile(@PathVariable long projectId) {
        return download(framing.designFile(projectId, Deliverable.Kind.SYSTEM), "DESIGN.md", "text/markdown");
    }

    @PostMapping("/deliverables/{deliverableId}/mockup")
    public FramingView mockup(@PathVariable long projectId, @PathVariable long deliverableId) {
        return framing.mockup(projectId, deliverableId, users.current());
    }

    /** The mockup's HTML (latest or given version), as JSON text for the viewer, or as a file with download=true. */
    @GetMapping("/deliverables/{deliverableId}/mockup")
    public ResponseEntity<String> mockupHtml(@PathVariable long projectId, @PathVariable long deliverableId,
                                             @RequestParam(required = false) Integer version, @RequestParam(defaultValue = "false") boolean download) {
        String html = framing.mockupHtml(projectId, deliverableId, version);
        return download ? download(html, "maquette-" + deliverableId + ".html", "text/html")
                : ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(html);
    }

    @PostMapping("/deliverables/{deliverableId}/mockup/restore")
    public FramingView restoreMockup(@PathVariable long projectId, @PathVariable long deliverableId, @RequestParam int version) {
        return framing.restoreMockup(projectId, deliverableId, version, users.current());
    }

    @PostMapping("/deliverables/{deliverableId}/variants")
    public FramingView variants(@PathVariable long projectId, @PathVariable long deliverableId, @RequestBody FramingView.Pick pick) {
        return framing.variants(projectId, deliverableId, users.current(), pick);
    }

    @PostMapping("/deliverables/{deliverableId}/variants/keep")
    public FramingView keepVariant(@PathVariable long projectId, @PathVariable long deliverableId, @RequestBody FramingView.KeepVariant keep) {
        return framing.keepVariant(projectId, deliverableId, users.current(), keep);
    }

    @PostMapping("/deliverables/{deliverableId}/variants/discard")
    public FramingView discardVariants(@PathVariable long projectId, @PathVariable long deliverableId) {
        return framing.discardVariants(projectId, deliverableId, users.current());
    }

    /** As an attachment: never rendered by the browser from our origin. */
    private static ResponseEntity<String> download(String body, String fileName, String type) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(type + ";charset=UTF-8")).body(body);
    }

    @PostMapping("/writing/plan")
    public FramingView proposePlan(@PathVariable long projectId) {
        return framing.proposePlan(projectId, users.current());
    }

    @PostMapping("/writing/plan/validate")
    public FramingView validatePlan(@PathVariable long projectId, @RequestBody FramingView.Keep keep) {
        return framing.validatePlan(projectId, users.current(), keep);
    }

    @PostMapping("/writing/plan/revise")
    public FramingView revisePlan(@PathVariable long projectId) {
        return framing.reviseWriting(projectId, null, FramingRound.Kind.PLAN, users.current());
    }

    @PostMapping("/deliverables/{deliverableId}/draft")
    public FramingView draft(@PathVariable long projectId, @PathVariable long deliverableId) {
        return framing.draft(projectId, deliverableId, users.current());
    }

    @PostMapping("/deliverables/{deliverableId}/validate")
    public FramingView validateDraft(@PathVariable long projectId, @PathVariable long deliverableId) {
        return framing.validateDraft(projectId, deliverableId, users.current());
    }

    @PostMapping("/deliverables/{deliverableId}/revise")
    public FramingView reviseDraft(@PathVariable long projectId, @PathVariable long deliverableId) {
        return framing.reviseWriting(projectId, deliverableId, null, users.current());
    }

    @PostMapping("/finish")
    public FramingView finish(@PathVariable long projectId) {
        return framing.finish(projectId, users.current());
    }
}
