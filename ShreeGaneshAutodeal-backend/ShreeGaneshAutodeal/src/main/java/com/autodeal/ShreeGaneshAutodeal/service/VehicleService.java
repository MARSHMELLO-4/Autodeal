package com.autodeal.ShreeGaneshAutodeal.service;

import com.autodeal.ShreeGaneshAutodeal.config.CacheNames;
import com.autodeal.ShreeGaneshAutodeal.domain.Category;
import com.autodeal.ShreeGaneshAutodeal.domain.DocumentType;
import com.autodeal.ShreeGaneshAutodeal.domain.SaleRecord;
import com.autodeal.ShreeGaneshAutodeal.domain.Vehicle;
import com.autodeal.ShreeGaneshAutodeal.domain.VehicleDocument;
import com.autodeal.ShreeGaneshAutodeal.domain.VehicleImage;
import com.autodeal.ShreeGaneshAutodeal.domain.VehicleStatus;
import com.autodeal.ShreeGaneshAutodeal.dto.*;
import com.autodeal.ShreeGaneshAutodeal.repository.*;
import com.autodeal.ShreeGaneshAutodeal.service.RabitMQ.RabbitmqSender;
import com.autodeal.ShreeGaneshAutodeal.service.websockets.VehicleWebSocketService;
import jakarta.mail.MessagingException;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
public class VehicleService {

	private final VehicleRepository vehicleRepository;
	private final VehicleDocumentRepository documentRepository;
	private final SaleRecordRepository saleRecordRepository;
	private final CategoryService categoryService;
	private final SupabaseStorageService storageService;
	private final VehicleImageRepository vehicleImageRepository;
	private final LLMService llmService;
	private final RabbitmqSender rabbitmqSender;
	private final GeminiService geminiService;
	private final PromoImageService promoImageService;
	private final NotificationService notificationService; //this service is just for the performance measurement purpose
	private final VehicleWebSocketService vehicleWebSocketService;

	@Value("${promo.mode:template}")
	private String promoMode;

	public VehicleService(VehicleRepository vehicleRepository, VehicleDocumentRepository documentRepository,
			SaleRecordRepository saleRecordRepository, CategoryService categoryService, SupabaseStorageService storageService,
						  VehicleImageRepository vehicleImageRepository, LLMService llmService, RabbitmqSender rabbitmqSender,
						  GeminiService geminiService, PromoImageService promoImageService, NotificationService notificationService,
						  VehicleWebSocketService vehicleWebSocketService) {
		this.vehicleRepository = vehicleRepository;
		this.documentRepository = documentRepository;
		this.saleRecordRepository = saleRecordRepository;
		this.categoryService = categoryService;
		this.storageService = storageService;
		this.vehicleImageRepository = vehicleImageRepository;
		this.llmService = llmService;
		this.rabbitmqSender = rabbitmqSender;
		this.geminiService = geminiService;
		this.promoImageService = promoImageService;
		this.notificationService = notificationService;
		this.vehicleWebSocketService = vehicleWebSocketService;
	}

	@Transactional(readOnly = true)
	@Cacheable(cacheNames = CacheNames.VEHICLE_SEARCHES,
			key = "T(com.autodeal.ShreeGaneshAutodeal.config.CacheKeys).vehicleSearch(#search, #categorySlug, #status, #minPrice, #maxPrice, #pageable)")
	public Page<VehicleSummaryResponse> search(String search, String categorySlug, VehicleStatus status,
			BigDecimal minPrice, BigDecimal maxPrice, Pageable pageable) {
		Pageable effectivePageable = pageable.getSort().isSorted()
				? pageable
				: PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "updatedAt"));
		return vehicleRepository.findAll(
				VehicleSpecifications.matches(search, categorySlug, status, minPrice, maxPrice),
				effectivePageable)
				.map(VehicleService::toSummary);
	}

	@Transactional(readOnly = true)
	public Page<VehicleSummaryResponse> searchPublic(String search, String categorySlug, VehicleStatus status,
			BigDecimal minPrice, BigDecimal maxPrice, Pageable pageable) {
		Pageable effectivePageable = pageable.getSort().isSorted()
				? pageable
				: PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "updatedAt"));
		return vehicleRepository.findAll(
				VehicleSpecifications.matchesPublic(search, categorySlug, status, minPrice, maxPrice),
				effectivePageable)
				.map(VehicleService::toSummary);
	}

	@Transactional(readOnly = true)
	public Page<VehicleSummaryResponse> searchOnSale(String search, String categorySlug, Pageable pageable) {
		Pageable effectivePageable = pageable.getSort().isSorted()
				? pageable
				: PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "updatedAt"));
		return vehicleRepository.findAll(
				VehicleSpecifications.matchesOnSale(search, categorySlug),
				effectivePageable)
				.map(VehicleService::toSummary);
	}

	@Transactional(readOnly = true)
	@Cacheable(cacheNames = CacheNames.PUBLIC_VEHICLE_DETAILS, key = "#id")
	public VehicleDetailResponse getPublicDetail(Long id) {
		return toDetail(getEntity(id), false);
	}

	@Transactional(readOnly = true)
	@Cacheable(cacheNames = CacheNames.ADMIN_VEHICLE_DETAILS, key = "#id")
	public VehicleDetailResponse getAdminDetail(Long id) {
		return toDetail(getEntity(id), true);
	}

	// Sync code
	@Caching(evict = {
			@CacheEvict(cacheNames = CacheNames.VEHICLE_SEARCHES, allEntries = true),
			@CacheEvict(cacheNames = CacheNames.SALES_REPORTS, allEntries = true)
	})
	public VehicleDetailResponse createSync(VehicleRequest request) {
		Vehicle vehicle = new Vehicle();
		apply(vehicle, request);

		long start = System.nanoTime();

		Vehicle savedVehicle = vehicleRepository.save(vehicle);
		//sync ai desc gen
		generateAndSaveAiDescription(savedVehicle.getId());

		//sync notifying subs
		try {
			notificationService.notifySubscribers(savedVehicle.getId());
		} catch (MessagingException e) {
			throw new RuntimeException(e);
		}

		long end = System.nanoTime();

		System.out.println(
				"Total create() time: " +
						((end - start) / 1_000_000) +
						" ms"
		);

		return toDetail(savedVehicle, true);
	}

	@Caching(evict = {
			@CacheEvict(cacheNames = CacheNames.VEHICLE_SEARCHES, allEntries = true),
			@CacheEvict(cacheNames = CacheNames.SALES_REPORTS, allEntries = true)
	})
	public VehicleDetailResponse createAsync(VehicleRequest request) {
		Vehicle vehicle = new Vehicle();
		apply(vehicle, request);

		long start = System.nanoTime();

		Vehicle savedVehicle = vehicleRepository.save(vehicle);

		boolean shouldGenerateAiDescription =
				savedVehicle.getDescription() == null ||
						savedVehicle.getDescription().isBlank();

		//using rabbit mq for async
		sendPostCommit(() -> {
			rabbitmqSender.sendVehicleCreated(savedVehicle.getId());
			if (shouldGenerateAiDescription) {
				rabbitmqSender.sendGenerateDescription(savedVehicle.getId());
			}
		});

		long end = System.nanoTime();

		System.out.println(
				"Total create() time: " +
						((end - start) / 1_000_000) +
						" ms"
		);

		return toDetail(savedVehicle, true);
	}


	@Caching(evict = {
			@CacheEvict(cacheNames = CacheNames.VEHICLE_SEARCHES, allEntries = true),
			@CacheEvict(cacheNames = CacheNames.PUBLIC_VEHICLE_DETAILS, key = "#id"),
			@CacheEvict(cacheNames = CacheNames.ADMIN_VEHICLE_DETAILS, key = "#id"),
			@CacheEvict(cacheNames = CacheNames.VEHICLE_IMAGES, key = "#id"),
			@CacheEvict(cacheNames = CacheNames.SALES_REPORTS, allEntries = true)
	})
	public VehicleDetailResponse update(Long id, VehicleRequest request) {
		Vehicle vehicle = getEntity(id);
		apply(vehicle, request);
		return toDetail(vehicle, true);
	}

	@Caching(evict = {
			@CacheEvict(cacheNames = CacheNames.VEHICLE_SEARCHES, allEntries = true),
			@CacheEvict(cacheNames = CacheNames.PUBLIC_VEHICLE_DETAILS, key = "#id"),
			@CacheEvict(cacheNames = CacheNames.ADMIN_VEHICLE_DETAILS, key = "#id"),
			@CacheEvict(cacheNames = CacheNames.VEHICLE_IMAGES, key = "#id"),
			@CacheEvict(cacheNames = CacheNames.VEHICLE_DOCUMENTS, key = "#id"),
			@CacheEvict(cacheNames = CacheNames.SALES_REPORTS, allEntries = true)
	})
	public void delete(Long id) {
		vehicleRepository.delete(getEntity(id));
	}

	@Caching(evict = {
			@CacheEvict(cacheNames = CacheNames.VEHICLE_SEARCHES, allEntries = true),
			@CacheEvict(cacheNames = CacheNames.PUBLIC_VEHICLE_DETAILS, key = "#vehicleId"),
			@CacheEvict(cacheNames = CacheNames.ADMIN_VEHICLE_DETAILS, key = "#vehicleId")
	})
	public void generateAndSaveAiDescription(Long vehicleId) {
		Vehicle vehicle = getEntity(vehicleId);
		String aiDescription = llmService.generateAiDescription(vehicle);
		vehicle.setDescription(aiDescription);
		vehicleRepository.save(vehicle);
	}

	public AiShareResponse generateAiShare(Long vehicleId) {
		Vehicle vehicle = getEntity(vehicleId);

		System.out.println("Vehicle ID : " + vehicleId);

		String imageUrl = vehicle.getThumbnailUrl() != null
				? vehicle.getThumbnailUrl()
				: vehicle.getImages().stream()
						.min(Comparator.comparingInt(img -> img.getDisplayOrder() == null ? 0 : img.getDisplayOrder()))
						.map(VehicleImage::getImageUrl)
						.orElse(null);

		if (imageUrl == null) {
			throw new IllegalArgumentException(
					"This bike has no photos yet. Add a photo before generating an AI share image.");
		}

		byte[] generated;
		if ("gemini".equalsIgnoreCase(promoMode)) {
			byte[] imageBytes = geminiService.downloadBikeImage(imageUrl);
			String mimeType = detectImageMimeType(imageUrl);
			generated = geminiService.generatePromoImage(vehicle, mimeType, imageBytes);
		} else {
			byte[] imageBytes = promoImageService.downloadBikeImage(imageUrl);
			generated = promoImageService.generatePromoImage(vehicle, imageBytes);
		}

		return new AiShareResponse(
				vehicle.getId(),
				vehicle.getTitle(),
				vehicle.getBrand(),
				vehicle.getModelName(),
				vehicle.getManufactureYear(),
				vehicle.getFuelType() == null ? null : vehicle.getFuelType().name(),
				vehicle.getKilometersDriven(),
				vehicle.getColor(),
				vehicle.getPrice() == null ? null : vehicle.getPrice().toPlainString(),
				Base64.getEncoder().encodeToString(generated),
				"image/png");
	}

	private String detectImageMimeType(String url) {
		String lower = url.toLowerCase();
		if (lower.contains(".png")) {
			return "image/png";
		}
		if (lower.contains(".webp")) {
			return "image/webp";
		}
		return "image/jpeg";
	}

	@Caching(evict = {
			@CacheEvict(cacheNames = CacheNames.ADMIN_VEHICLE_DETAILS, key = "#vehicleId"),
			@CacheEvict(cacheNames = CacheNames.VEHICLE_DOCUMENTS, key = "#vehicleId")
	})
	public VehicleDocumentResponse uploadDocument(Long vehicleId, DocumentType type, String title, MultipartFile file) {
		Vehicle vehicle = getEntity(vehicleId);
		StoredDocument storedDocument = storageService.uploadVehicleDocument(vehicleId, file);
		VehicleDocument document = new VehicleDocument();
		document.setVehicle(vehicle);
		DocumentType resolvedType = type == null ? DocumentType.OTHER : type;
		document.setType(resolvedType);
		String vehicleNumber = CategoryService.blankToNull(vehicle.getRegistrationNumber()) == null
				? "VEHICLE-" + vehicle.getId()
				: vehicle.getRegistrationNumber().trim();
		document.setTitle("%s %s".formatted(resolvedType.name(), vehicleNumber));
		document.setFileUrl(storedDocument.fileUrl());
		document.setStoragePath(storedDocument.storagePath());
		document.setContentType(storedDocument.contentType());
		document.setFileSize(storedDocument.fileSize());
		return toDocumentResponse(documentRepository.save(document));
	}

	@Caching(evict = {
			@CacheEvict(cacheNames = CacheNames.VEHICLE_SEARCHES, allEntries = true),
			@CacheEvict(cacheNames = CacheNames.PUBLIC_VEHICLE_DETAILS, key = "#vehicleId"),
			@CacheEvict(cacheNames = CacheNames.ADMIN_VEHICLE_DETAILS, key = "#vehicleId"),
			@CacheEvict(cacheNames = CacheNames.VEHICLE_IMAGES, key = "#vehicleId")
	})
	public List<VehicleImageResponse> uploadImages(Long vehicleId, List<MultipartFile> files, Integer startOrder,
			String altText) {
		System.out.println("request came till service");
		if (files == null || files.isEmpty()) {
			throw new IllegalArgumentException("At least one bike photo is required");
		}
		Vehicle vehicle = getEntity(vehicleId);
		boolean hadImages = !vehicle.getImages().isEmpty();
		int nextOrder = startOrder == null ? nextImageOrder(vehicle) : Math.max(startOrder, 0);
		List<VehicleImage> uploadedImages = new ArrayList<>();
		for (MultipartFile file : files) {
			StoredDocument storedImage = storageService.uploadVehicleImage(vehicleId, file);
			VehicleImage image = new VehicleImage();
			image.setImageUrl(storedImage.fileUrl());
			image.setAltText(CategoryService.blankToNull(altText) == null ? vehicle.getTitle() : altText.trim());
			image.setDisplayOrder(nextOrder++);
			vehicle.addImage(image);
			uploadedImages.add(image);
		}
		if (!uploadedImages.isEmpty() && (!hadImages || CategoryService.blankToNull(vehicle.getThumbnailUrl()) == null)) {
			vehicle.setThumbnailUrl(uploadedImages.get(0).getImageUrl());
		}
		vehicleRepository.saveAndFlush(vehicle);
		return uploadedImages.stream()
				.sorted(Comparator.comparing(VehicleImage::getDisplayOrder).thenComparing(VehicleImage::getId))
				.map(VehicleService::toImageResponse)
				.toList();
	}

	@Transactional(readOnly = true)
	@Cacheable(cacheNames = CacheNames.VEHICLE_IMAGES, key = "#vehicleId")
	public List<VehicleImageResponse> getVehicleImages(Long vehicleId) {

		if (!vehicleRepository.existsById(vehicleId)) {
			throw new EntityNotFoundException(
					"Vehicle not found: " + vehicleId);
		}

		return vehicleImageRepository
				.findByVehicleIdOrderByDisplayOrderAsc(vehicleId)
				.stream()
				.map(VehicleService::toImageResponse)
				.toList();
	}

	@Transactional(readOnly = true)
	@Cacheable(cacheNames = CacheNames.VEHICLE_DOCUMENTS, key = "#vehicleId")
	public List<VehicleDocumentResponse> getDocuments(Long vehicleId) {
		if (!vehicleRepository.existsById(vehicleId)) {
			throw new EntityNotFoundException("Vehicle not found: " + vehicleId);
		}
		return documentRepository.findByVehicleIdOrderByUploadedAtDesc(vehicleId).stream()
				.map(VehicleService::toDocumentResponse)
				.toList();
	}

	@Caching(evict = {
			@CacheEvict(cacheNames = CacheNames.ADMIN_VEHICLE_DETAILS, allEntries = true),
			@CacheEvict(cacheNames = CacheNames.VEHICLE_DOCUMENTS, allEntries = true)
	})
	public void deleteDocument(Long documentId) {
		VehicleDocument document = documentRepository.findById(documentId)
				.orElseThrow(() -> new EntityNotFoundException("Document not found: " + documentId));
		documentRepository.delete(document);
	}

	@Caching(evict = {
			@CacheEvict(cacheNames = CacheNames.VEHICLE_SEARCHES, allEntries = true),
			@CacheEvict(cacheNames = CacheNames.PUBLIC_VEHICLE_DETAILS, key = "#vehicleId"),
			@CacheEvict(cacheNames = CacheNames.ADMIN_VEHICLE_DETAILS, key = "#vehicleId"),
			@CacheEvict(cacheNames = CacheNames.SALES_REPORTS, allEntries = true)
	})
	public SaleRecordResponse markSold(Long vehicleId, SaleRecordRequest request) {
		Vehicle vehicle = getEntity(vehicleId);
		if (vehicle.getStatus() == VehicleStatus.SOLD && !vehicle.getSales().isEmpty()) {
			throw new IllegalArgumentException("Vehicle is already marked as sold");
		}
		SaleRecord saleRecord = new SaleRecord();
		saleRecord.setVehicle(vehicle);
		saleRecord.setSalePrice(request.salePrice());
		saleRecord.setSaleDate(request.saleDate() == null ? LocalDate.now() : request.saleDate());
		saleRecord.setBuyerName(CategoryService.blankToNull(request.buyerName()));
		saleRecord.setBuyerPhone(CategoryService.blankToNull(request.buyerPhone()));
		saleRecord.setNotes(CategoryService.blankToNull(request.notes()));
		vehicle.setStatus(VehicleStatus.SOLD);
		vehicle.addSale(saleRecord);
		SaleRecord savedSaleRecord = saleRecordRepository.save(saleRecord);
		//now here we will call the rabitMQ
		sendPostCommit(() -> {
			rabbitmqSender.sendVehicleSold(vehicleId);
		});
		return toSaleResponse(savedSaleRecord);
	}

	@Transactional(readOnly = true)
	@Cacheable(cacheNames = CacheNames.SALES_REPORTS,
			key = "T(com.autodeal.ShreeGaneshAutodeal.config.CacheKeys).salesReport(#fromDate, #toDate)")
	public SalesReportResponse salesReport(LocalDate fromDate, LocalDate toDate) {
		List<SaleRecord> sales = findSalesForReport(fromDate, toDate);
		List<SaleRecordResponse> rows = sales.stream()
				.map(VehicleService::toSaleResponse)
				.toList();
		BigDecimal totalRevenue = rows.stream()
				.map(SaleRecordResponse::salePrice)
				.reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal average = rows.isEmpty()
				? BigDecimal.ZERO
				: totalRevenue.divide(BigDecimal.valueOf(rows.size()), 2, RoundingMode.HALF_UP);
		return new SalesReportResponse(
				totalRevenue,
				rows.size(),
				vehicleRepository.countByStatus(VehicleStatus.AVAILABLE),
				vehicleRepository.countByStatus(VehicleStatus.RESERVED),
				vehicleRepository.countByStatus(VehicleStatus.SOLD),
				average,
				rows);
	}

	@Transactional
	@Caching(evict = {
			@CacheEvict(cacheNames = CacheNames.VEHICLE_SEARCHES, allEntries = true),
			@CacheEvict(cacheNames = CacheNames.PUBLIC_VEHICLE_DETAILS, key = "#id"),
			@CacheEvict(cacheNames = CacheNames.ADMIN_VEHICLE_DETAILS, key = "#id")
	})
	public SalePriceUpdateResponse updateSalePrice(
			Long id,
			SalePriceUpdateRequest request) {

		Vehicle vehicle = getEntity(id);

		if (request.getSalePrice() == null) {
			throw new IllegalArgumentException("Sale price cannot be null");
		}

		if (request.getSalePrice() < 0) {
			throw new IllegalArgumentException("Sale price cannot be negative");
		}

		vehicle.setSalePrice(request.getSalePrice());

		Vehicle updatedVehicle = vehicleRepository.save(vehicle);
		sendPostCommit(() -> vehicleWebSocketService.publishVehicleUpdated(updatedVehicle.getId()));

		return new SalePriceUpdateResponse("Sale Price Updated Sucessfully");
	}

	private List<SaleRecord> findSalesForReport(LocalDate fromDate, LocalDate toDate) {
		if (fromDate != null && toDate != null) {
			return saleRecordRepository.findReportRowsBetween(fromDate, toDate);
		}
		if (fromDate != null) {
			return saleRecordRepository.findReportRowsFrom(fromDate);
		}
		if (toDate != null) {
			return saleRecordRepository.findReportRowsTo(toDate);
		}
		return saleRecordRepository.findAllReportRows();
	}

	private Vehicle getEntity(Long id) {
		return vehicleRepository.findById(id)
				.orElseThrow(() -> new EntityNotFoundException("Vehicle not found: " + id));
	}

	private void apply(Vehicle vehicle, VehicleRequest request) {
		Category category = categoryService.getEntity(request.categoryId());
		vehicle.setTitle(request.title().trim());
		vehicle.setRegistrationNumber(CategoryService.blankToNull(request.registrationNumber()));
		vehicle.setBrand(request.brand().trim());
		vehicle.setModelName(request.modelName().trim());
		vehicle.setVariantName(CategoryService.blankToNull(request.variantName()));
		vehicle.setManufactureYear(request.manufactureYear());
		vehicle.setRegistrationYear(request.registrationYear());
		vehicle.setKilometersDriven(request.kilometersDriven());
		vehicle.setFuelType(request.fuelType());
		vehicle.setOwnerSerial(request.ownerSerial());
		vehicle.setColor(CategoryService.blankToNull(request.color()));
		vehicle.setPrice(request.price());
		String description = CategoryService.blankToNull(request.description());
		if (description != null) {
			vehicle.setDescription(description);
		} else if (vehicle.getId() == null) {
			vehicle.setDescription(null);
		}
		vehicle.setStatus(request.status() == null ? VehicleStatus.AVAILABLE : request.status());
		vehicle.setCategory(category);
		vehicle.setLocation(CategoryService.blankToNull(request.location()));
		List<VehicleImage> images = toImages(request.images());
		vehicle.replaceImages(images);
		String fallbackThumbnail = images.stream()
				.min(Comparator.comparing(VehicleImage::getDisplayOrder))
				.map(VehicleImage::getImageUrl)
				.orElse(null);
		vehicle.setThumbnailUrl(CategoryService.blankToNull(request.thumbnailUrl()) == null
				? fallbackThumbnail
				: request.thumbnailUrl().trim());
	}

	private void sendPostCommit(Runnable dispatch) {

		if (TransactionSynchronizationManager.isActualTransactionActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					dispatch.run();
				}
			});
		} else {
			dispatch.run();
		}
	}

	private static List<VehicleImage> toImages(List<VehicleImageRequest> requests) {
		if (requests == null) {
			return List.of();
		}
		return requests.stream()
				.map(request -> {
					VehicleImage image = new VehicleImage();
					image.setImageUrl(request.imageUrl().trim());
					image.setAltText(CategoryService.blankToNull(request.altText()));
					image.setDisplayOrder(request.displayOrder() == null ? 0 : request.displayOrder());
					return image;
				})
				.toList();
	}

	private static int nextImageOrder(Vehicle vehicle) {
		return vehicle.getImages().stream()
				.map(VehicleImage::getDisplayOrder)
				.filter(order -> order != null)
				.max(Integer::compareTo)
				.map(order -> order + 1)
				.orElse(0);
	}

	private static VehicleSummaryResponse toSummary(Vehicle vehicle) {
		return new VehicleSummaryResponse(
				vehicle.getId(),
				vehicle.getTitle(),
				vehicle.getBrand(),
				vehicle.getModelName(),
				vehicle.getManufactureYear(),
				vehicle.getKilometersDriven(),
				vehicle.getFuelType(),
				vehicle.getPrice(),
				vehicle.getSalePrice(),
				vehicle.getStatus(),
				CategoryService.toResponse(vehicle.getCategory()),
				vehicle.getThumbnailUrl(),
				vehicle.getLocation(),
				vehicle.getUpdatedAt());
	}

	private static VehicleDetailResponse toDetail(Vehicle vehicle, boolean includePrivateData) {
		List<VehicleDocumentResponse> documents = includePrivateData
				? vehicle.getDocuments().stream().map(VehicleService::toDocumentResponse).toList()
				: List.of();
		List<SaleRecordResponse> sales = includePrivateData
				? vehicle.getSales().stream().map(VehicleService::toSaleResponse).toList()
				: List.of();
		return new VehicleDetailResponse(
				vehicle.getId(),
				vehicle.getTitle(),
				vehicle.getRegistrationNumber(),
				vehicle.getBrand(),
				vehicle.getModelName(),
				vehicle.getVariantName(),
				vehicle.getManufactureYear(),
				vehicle.getRegistrationYear(),
				vehicle.getKilometersDriven(),
				vehicle.getFuelType(),
				vehicle.getOwnerSerial(),
				vehicle.getColor(),
				vehicle.getPrice(),
				vehicle.getDescription(),
				vehicle.getStatus(),
				CategoryService.toResponse(vehicle.getCategory()),
				vehicle.getThumbnailUrl(),
				vehicle.getLocation(),
				vehicle.getImages().stream()
						.sorted(Comparator.comparing(VehicleImage::getDisplayOrder).thenComparing(VehicleImage::getId))
						.map(VehicleService::toImageResponse)
						.toList(),
				documents,
				sales,
				vehicle.getSalePrice(),
				vehicle.getCreatedAt(),
				vehicle.getUpdatedAt());
	}

	private static VehicleImageResponse toImageResponse(VehicleImage image) {
		return new VehicleImageResponse(image.getId(), image.getImageUrl(), image.getAltText(), image.getDisplayOrder());
	}

	private static VehicleDocumentResponse toDocumentResponse(VehicleDocument document) {
		return new VehicleDocumentResponse(
				document.getId(),
				document.getVehicle().getId(),
				document.getType(),
				document.getTitle(),
				document.getFileUrl(),
				document.getStoragePath(),
				document.getContentType(),
				document.getFileSize(),
				document.getUploadedAt());
	}

	private static SaleRecordResponse toSaleResponse(SaleRecord saleRecord) {
		return new SaleRecordResponse(
				saleRecord.getId(),
				saleRecord.getVehicle().getId(),
				saleRecord.getVehicle().getTitle(),
				saleRecord.getSalePrice(),
				saleRecord.getSaleDate(),
				saleRecord.getBuyerName(),
				saleRecord.getBuyerPhone(),
				saleRecord.getNotes(),
				saleRecord.getCreatedAt());
	}

	private static String defaultDocumentTitle(MultipartFile file) {
		return file.getOriginalFilename() == null || file.getOriginalFilename().isBlank()
				? "Vehicle document"
				: file.getOriginalFilename();
	}
}
