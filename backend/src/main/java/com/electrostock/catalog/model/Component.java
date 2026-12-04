package com.electrostock.catalog.model;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "components")
public class Component {

    @Id
    private String id;

    private String partNumber;

    @Indexed(unique = true)
    private String partNumberNormalized;

    private String name;

    @Indexed
    private String categoryId;

    private String manufacturer;

    private String packageType;

    private String unit;

    @Indexed
    private String storageLocation;

    private int reorderThreshold;

    private int currentStock;

    private long ledgerSequence;

    @Version
    private Long version;

    private Map<String, String> specifications = new LinkedHashMap<>();

    private String specificationsText;

    private String description;

    @Indexed
    private boolean active = true;

    private Instant createdAt;

    private Instant updatedAt;

    public Component() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getPartNumber() {
        return partNumber;
    }

    public void setPartNumber(String partNumber) {
        this.partNumber = partNumber;
    }

    public String getPartNumberNormalized() {
        return partNumberNormalized;
    }

    public void setPartNumberNormalized(String partNumberNormalized) {
        this.partNumberNormalized = partNumberNormalized;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(String categoryId) {
        this.categoryId = categoryId;
    }

    public String getManufacturer() {
        return manufacturer;
    }

    public void setManufacturer(String manufacturer) {
        this.manufacturer = manufacturer;
    }

    public String getPackageType() {
        return packageType;
    }

    public void setPackageType(String packageType) {
        this.packageType = packageType;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public String getStorageLocation() {
        return storageLocation;
    }

    public void setStorageLocation(String storageLocation) {
        this.storageLocation = storageLocation;
    }

    public int getReorderThreshold() {
        return reorderThreshold;
    }

    public void setReorderThreshold(int reorderThreshold) {
        this.reorderThreshold = reorderThreshold;
    }

    public int getCurrentStock() {
        return currentStock;
    }

    public void setCurrentStock(int currentStock) {
        this.currentStock = currentStock;
    }

    public long getLedgerSequence() {
        return ledgerSequence;
    }

    public void setLedgerSequence(long ledgerSequence) {
        this.ledgerSequence = ledgerSequence;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public Map<String, String> getSpecifications() {
        return specifications;
    }

    public void setSpecifications(Map<String, String> specifications) {
        this.specifications = specifications != null ? new LinkedHashMap<>(specifications) : new LinkedHashMap<>();
    }

    public String getSpecificationsText() {
        return specificationsText;
    }

    public void setSpecificationsText(String specificationsText) {
        this.specificationsText = specificationsText;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
