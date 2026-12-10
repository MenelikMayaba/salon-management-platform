package za.co.salon.catalogue.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import za.co.salon.catalogue.dto.ProductCategoryRequest;
import za.co.salon.catalogue.dto.ProductCategoryResponse;
import za.co.salon.catalogue.dto.ProductCreateRequest;
import za.co.salon.catalogue.dto.ProductRequest;
import za.co.salon.catalogue.dto.ProductResponse;
import za.co.salon.catalogue.entity.Product;
import za.co.salon.catalogue.entity.ProductCategory;
import za.co.salon.catalogue.entity.TaxCode;
import za.co.salon.catalogue.repository.ProductCategoryRepository;
import za.co.salon.catalogue.repository.ProductRepository;
import za.co.salon.catalogue.repository.TaxCodeRepository;
import za.co.salon.inventory.entity.ProductStockBalance;
import za.co.salon.inventory.repository.ProductStockBalanceRepository;
import za.co.salon.inventory.service.InventoryService;
import za.co.salon.shared.security.BusinessAuthorizationService;
import za.co.salon.shared.security.BusinessContext;
import za.co.salon.shared.security.SecurityUtils;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Product catalogue: categories and products. Same cross-tenant validation and
 * batch-fetch patterns as the service catalogue.
 */
@Service
public class ProductCatalogueService {

    private final ProductCategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final TaxCodeRepository taxCodeRepository;
    private final ProductStockBalanceRepository stockBalanceRepository;
    private final InventoryService inventoryService;
    private final BusinessAuthorizationService authz;
    private final BusinessContext businessContext;

    public ProductCatalogueService(ProductCategoryRepository categoryRepository,
                                   ProductRepository productRepository,
                                   TaxCodeRepository taxCodeRepository,
                                   ProductStockBalanceRepository stockBalanceRepository,
                                   InventoryService inventoryService,
                                   BusinessAuthorizationService authz,
                                   BusinessContext businessContext) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.taxCodeRepository = taxCodeRepository;
        this.stockBalanceRepository = stockBalanceRepository;
        this.inventoryService = inventoryService;
        this.authz = authz;
        this.businessContext = businessContext;
    }

    @Transactional
    public ProductCategoryResponse createCategory(ProductCategoryRequest request) {
        ProductCategory category = new ProductCategory();
        category.setBusinessId(businessContext.getBusinessId());
        category.setName(request.getName());
        category.setActive(request.isActive());
        return toCategoryResponse(categoryRepository.save(category));
    }

    @Transactional(readOnly = true)
    public ProductCategoryResponse getCategory(Long id) {
        ProductCategory category = categoryRepository.findByIdAndBusinessId(id, businessContext.getBusinessId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product category not found"));
        return toCategoryResponse(category);
    }

    @Transactional(readOnly = true)
    public Page<ProductCategoryResponse> listCategories(Pageable pageable) {
        return categoryRepository.findAllByBusinessId(businessContext.getBusinessId(), pageable)
                .map(this::toCategoryResponse);
    }

    @Transactional
    public ProductCategoryResponse updateCategory(Long id, ProductCategoryRequest request) {
        ProductCategory category = categoryRepository.findByIdAndBusinessId(id, businessContext.getBusinessId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product category not found"));
        authz.assertBusinessOwnership(category);
        category.setName(request.getName());
        category.setActive(request.isActive());
        return toCategoryResponse(categoryRepository.save(category));
    }

    @Transactional
    public ProductResponse createProduct(ProductCreateRequest request) {
        validateOpeningStockRequest(request);
        Product product = new Product();
        product.setBusinessId(businessContext.getBusinessId());
        applyProductRequest(product, request, true);
        Product saved = productRepository.save(product);
        // Blueprint 3.6: every product gets its zero balance row at creation, so
        // the FOR UPDATE lock in stock movements always attaches to a real row -
        // never to a gap. This is the ONLY place balance rows are born.
        ProductStockBalance balance = new ProductStockBalance();
        balance.setBusinessId(saved.getBusinessId());
        balance.setProductId(saved.getId());
        balance.setQuantityOnHand(java.math.BigDecimal.ZERO);
        balance.setAverageUnitCost(java.math.BigDecimal.ZERO);
        stockBalanceRepository.save(balance);
        if (hasPositiveOpeningQuantity(request)) {
            inventoryService.recordOpeningBalance(saved.getBusinessId(), saved.getId(),
                    request.getOpeningQuantity(), request.getOpeningUnitCost(), SecurityUtils.currentUserId());
        }
        return toProductResponse(saved, categoryNameOf(saved));
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(Long id) {
        Product product = productRepository.findByIdAndBusinessId(id, businessContext.getBusinessId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
        return toProductResponse(product, categoryNameOf(product));
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> listProducts(Pageable pageable) {
        Page<Product> page = productRepository.findAllByBusinessId(businessContext.getBusinessId(), pageable);
        Map<Long, String> categoryNames = batchFetchCategoryNames(page);
        return page.map(product -> toProductResponse(product, categoryNames.get(product.getCategoryId())));
    }

    @Transactional
    public ProductResponse updateProduct(Long id, ProductRequest request) {
        Product product = productRepository.findByIdAndBusinessId(id, businessContext.getBusinessId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
        authz.assertBusinessOwnership(product);
        applyProductRequest(product, request, false);
        return toProductResponse(productRepository.save(product), categoryNameOf(product));
    }

    private void validateOpeningStockRequest(ProductCreateRequest request) {
        BigDecimal quantity = valueOrZero(request.getOpeningQuantity());
        BigDecimal unitCost = valueOrZero(request.getOpeningUnitCost());
        if (quantity.compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Opening quantity cannot be negative");
        }
        if (unitCost.compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Opening unit cost cannot be negative");
        }
        boolean hasQuantity = quantity.compareTo(BigDecimal.ZERO) > 0;
        boolean hasUnitCost = unitCost.compareTo(BigDecimal.ZERO) > 0;
        if (hasUnitCost && !hasQuantity) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Opening unit cost requires a positive opening quantity");
        }
        if (hasQuantity && !hasUnitCost) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Opening quantity requires a positive opening unit cost");
        }
        if (hasQuantity && !request.isTrackInventory()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Opening stock can only be captured for inventory-tracked products");
        }
    }

    private boolean hasPositiveOpeningQuantity(ProductCreateRequest request) {
        return request.getOpeningQuantity() != null
                && request.getOpeningQuantity().compareTo(BigDecimal.ZERO) > 0;
    }

    private BigDecimal valueOrZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private void applyProductRequest(Product product, ProductRequest request, boolean creating) {
        ProductCategory category = validateCategoryBelongsToBusiness(request.getCategoryId());
        TaxCode taxCode = validateTaxCodeBelongsToBusiness(request.getTaxCodeId());
        boolean categoryChanged = creating || !request.getCategoryId().equals(product.getCategoryId());
        boolean taxCodeChanged = creating || !Objects.equals(request.getTaxCodeId(), product.getTaxCodeId());
        if (categoryChanged && !category.isActive()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Product category is inactive");
        }
        if (taxCodeChanged && taxCode != null && !taxCode.isActive()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Tax code is inactive");
        }
        product.setCategoryId(request.getCategoryId());
        product.setName(request.getName());
        product.setSku(request.getSku());
        product.setBarcode(request.getBarcode());
        product.setSellingPrice(request.getSellingPrice());
        product.setReorderLevel(request.getReorderLevel());
        product.setTrackInventory(request.isTrackInventory());
        product.setTaxCodeId(request.getTaxCodeId());
        product.setActive(request.isActive());
    }

    private ProductCategory validateCategoryBelongsToBusiness(Long categoryId) {
        return categoryRepository.findByIdAndBusinessId(categoryId, businessContext.getBusinessId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Product category does not exist in this business"));
    }

    private za.co.salon.catalogue.entity.TaxCode validateTaxCodeBelongsToBusiness(Long taxCodeId) {
        if (taxCodeId == null) {
            return null;
        }
        return taxCodeRepository.findByIdAndBusinessId(taxCodeId, businessContext.getBusinessId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Tax code does not exist in this business"));
    }

    /**
     * Blueprint rule 15: batch-fetch category names in one query, never per row.
     */
    private Map<Long, String> batchFetchCategoryNames(Page<Product> page) {
        Set<Long> categoryIds = new HashSet<>();
        for (Product product : page.getContent()) {
            categoryIds.add(product.getCategoryId());
        }
        Map<Long, String> names = new HashMap<>();
        for (ProductCategory category : categoryRepository.findAllById(categoryIds)) {
            names.put(category.getId(), category.getName());
        }
        return names;
    }

    private String categoryNameOf(Product product) {
        return categoryRepository.findById(product.getCategoryId())
                .map(ProductCategory::getName)
                .orElse(null);
    }

    private ProductCategoryResponse toCategoryResponse(ProductCategory category) {
        ProductCategoryResponse response = new ProductCategoryResponse();
        response.setId(category.getId());
        response.setName(category.getName());
        response.setActive(category.isActive());
        return response;
    }

    private ProductResponse toProductResponse(Product product, String categoryName) {
        ProductResponse response = new ProductResponse();
        response.setId(product.getId());
        response.setCategoryId(product.getCategoryId());
        response.setCategoryName(categoryName);
        response.setName(product.getName());
        response.setSku(product.getSku());
        response.setBarcode(product.getBarcode());
        response.setSellingPrice(product.getSellingPrice());
        response.setReorderLevel(product.getReorderLevel());
        response.setTrackInventory(product.isTrackInventory());
        response.setTaxCodeId(product.getTaxCodeId());
        response.setActive(product.isActive());
        return response;
    }
}
