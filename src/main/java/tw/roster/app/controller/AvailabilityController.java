package tw.roster.app.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.service.AvailabilityService;

@RestController
@RequestMapping("/api/availability")
public class AvailabilityController {
    private final AvailabilityService service;

    public AvailabilityController(AvailabilityService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AvailabilityDtos.SubmissionResponse submit(@Valid @RequestBody AvailabilityDtos.SubmissionRequest request) {
        return new AvailabilityDtos.SubmissionResponse(service.save(request));
    }
}
