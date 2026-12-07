package za.co.salon.catalogue.controller;

import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.salon.catalogue.dto.ServiceRequest;
import za.co.salon.catalogue.dto.ServiceResponse;
import za.co.salon.catalogue.service.ServiceCatalogueService;

@RestController
@RequestMapping("/api/v1/services")
public class ServiceController {

    private final ServiceCatalogueService catalogueService;

    public ServiceController(ServiceCatalogueService catalogueService) {
        this.catalogueService = catalogueService;
    }

    @PostMapping
    @PreAuthorize("@authz.hasRole('OWNER','MANAGER')")
    public ResponseEntity<ServiceResponse> create(@Valid @RequestBody ServiceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(catalogueService.createService(request));
    }

    @GetMapping
    @PreAuthorize("@authz.requireMembership()")
    public Page<ServiceResponse> list(Pageable pageable) {
        return catalogueService.listServices(pageable);
    }

    @GetMapping("/{id}")
    @PreAuthorize("@authz.requireMembership()")
    public ServiceResponse get(@PathVariable Long id) {
        return catalogueService.getService(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@authz.hasRole('OWNER','MANAGER')")
    public ServiceResponse update(@PathVariable Long id, @Valid @RequestBody ServiceRequest request) {
        return catalogueService.updateService(id, request);
    }
}
