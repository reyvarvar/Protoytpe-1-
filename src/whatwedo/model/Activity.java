package whatwedo.model;

import java.time.*;
import java.util.*;

public abstract class Activity {
    public enum Priority { Wajib, Tinggi, Sedang, Rendah }
    public enum Frequency { Daily, Weekly, Monthly, OneTime }
    public record Rule(Frequency frequency, Set<DayOfWeek> days) {
        public Rule {
            Objects.requireNonNull(frequency);
            days = Set.copyOf(days);
            if (frequency == Frequency.Weekly && days.isEmpty())
                throw new IllegalArgumentException("Pilih hari untuk jadwal mingguan.");
        }
        public boolean matches(LocalDate date, LocalDate start) {
            return switch (frequency) {
                case Daily -> true;
                case Weekly -> days.contains(date.getDayOfWeek());
                case Monthly -> date.getDayOfMonth() == start.getDayOfMonth();
                case OneTime -> date.equals(start);
            };
        }
    }
    public record Details(UUID id, String name, String category, String notes, Priority priority,
                          boolean mandatory, LocalDate start, LocalDate end, Rule rule) {
        public Details {
            Objects.requireNonNull(id); Objects.requireNonNull(priority); Objects.requireNonNull(start);
            Objects.requireNonNull(rule); Objects.requireNonNull(notes);
            name = name.strip(); category = category.strip();
            if (name.isEmpty() || category.isEmpty()) throw new IllegalArgumentException("Nama dan kategori wajib diisi.");
            if (end != null && end.isBefore(start)) throw new IllegalArgumentException("Tanggal akhir mendahului tanggal mulai.");
        }
    }
    private final Details details;
    private boolean active = true;
    private final Set<LocalDate> completed = new HashSet<>();
    protected Activity(Details details) { this.details = Objects.requireNonNull(details); }
    public Details details() { return details; }
    public UUID id() { return details.id(); }
    public String name() { return details.name(); }
    public boolean active() { return active; }
    public void setActive(boolean value) { active = value; }
    public boolean protectedTime() { return details.mandatory() || details.priority() == Priority.Wajib; }
    public boolean within(LocalDate date) {
        return !date.isBefore(details.start()) && (details.end() == null || !date.isAfter(details.end()));
    }
    public boolean occurs(LocalDate date) { return within(date) && details.rule().matches(date, details.start()); }
    public void setDone(LocalDate date, boolean done) {
        if (!occurs(date)) throw new IllegalArgumentException("Tanggal bukan kejadian aktivitas.");
        if (done) completed.add(date); else completed.remove(date);
    }
    public Set<LocalDate> completed() { return Set.copyOf(completed); }
    public LocalDate deadline() { return null; }
    public abstract double load(LocalDate date, boolean peak);
    public double load(LocalDate date, boolean peak, LocalDate asOf) { return load(date, peak); }
    public abstract double calculateWeeklyLoad(boolean isPeakWeek);
    protected double week(boolean peak) {
        LocalDate start = LocalDate.now().with(DayOfWeek.MONDAY);
        double sum = 0;
        for (int i = 0; i < 7; i++) sum += load(start.plusDays(i), peak);
        return active ? sum : 0;
    }
    public static double finite(double value, double min, double max, String field) {
        if (!Double.isFinite(value) || value < min || value > max)
            throw new IllegalArgumentException(field + " harus antara " + min + " dan " + max + ".");
        return value;
    }
    @Override public String toString() { return name(); }
}
