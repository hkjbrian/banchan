package com.banchan.server.store;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

@Converter
public class BusinessDaysConverter implements AttributeConverter<Set<DayOfWeek>, String> {

    @Override
    public String convertToDatabaseColumn(Set<DayOfWeek> days) {
        if (days == null) {
            return "";
        }
        return days.stream()
                .sorted(Comparator.naturalOrder())
                .map(day -> day.name().substring(0, 3))
                .collect(Collectors.joining(","));
    }

    @Override
    public Set<DayOfWeek> convertToEntityAttribute(String column) {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        if (column == null || column.isBlank()) {
            return days;
        }
        Arrays.stream(column.split(","))
                .map(String::trim)
                .map(BusinessDaysConverter::toDayOfWeek)
                .forEach(days::add);
        return days;
    }

    private static DayOfWeek toDayOfWeek(String abbreviation) {
        return Arrays.stream(DayOfWeek.values())
                .filter(day -> day.name().startsWith(abbreviation))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("알 수 없는 요일: " + abbreviation));
    }
}
