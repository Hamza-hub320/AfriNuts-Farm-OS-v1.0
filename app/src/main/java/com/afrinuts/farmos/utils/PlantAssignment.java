package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.UserEntity;
import java.util.*;

/** An empty stage selection grants all recording stages on the assigned line. */
public final class PlantAssignment {
    private PlantAssignment() {}
    public static int line(UserEntity u) {
        return u == null || u.getPlantLine() == null || u.getPlantLine() < 1 ? 1 : u.getPlantLine();
    }
    public static SortedSet<Integer> stages(UserEntity u) {
        TreeSet<Integer> result = new TreeSet<>();
        if (u == null) return result;
        if (u.getPlantStages() == null) { if (u.getPlantStage() != null) result.add(u.getPlantStage()); }
        else if (!u.getPlantStages().isEmpty()) for (String s : u.getPlantStages().split(",")) {
            try { result.add(Integer.valueOf(s.trim())); } catch (NumberFormatException ignored) { result.add(-1); }
        }
        return result;
    }
    private static void add(Collection<Integer> out, Number n) {
        if (n != null && n.intValue() >= 2 && n.intValue() <= 9) out.add(n.intValue());
    }
    public static boolean allows(UserEntity u, int stage) {
        if (u == null || line(u) != 1 || stage < 2 || stage > 9) return false;
        Set<Integer> selected = stages(u);
        return selected.isEmpty() || selected.contains(stage);
    }
    public static void set(UserEntity u, int line, Collection<Integer> selected) {
        TreeSet<Integer> valid = new TreeSet<>();
        if (selected != null) for (Integer stage : selected) add(valid, stage);
        u.setPlantLine(Math.max(1, line));
        StringJoiner joined = new StringJoiner(",");
        for (Integer stage : valid) joined.add(stage.toString());
        u.setPlantStages(joined.toString());
        u.setPlantStage(valid.isEmpty() ? null : valid.first());
    }
    public static void clear(UserEntity u) {
        u.setPlantLine(null); u.setPlantStages(null); u.setPlantStage(null);
    }
    public static void read(UserEntity u, Object line, Object stages, Object legacy) {
        int n = line instanceof Number ? ((Number) line).intValue() : 1;
        List<Integer> selected = new ArrayList<>();
        if (stages instanceof List<?>) {
            for (Object s : (List<?>) stages) { if (s instanceof Number) selected.add(((Number)s).intValue()); else selected.add(-1); }
        } else if (legacy instanceof Number) selected.add(((Number)legacy).intValue());
        set(u, n, selected);
        if (!selected.isEmpty() && stages(u).size() != new TreeSet<>(selected).size()) {
            TreeSet<Integer> sorted = new TreeSet<>(selected);
            StringJoiner joined = new StringJoiner(",");
            for (Integer stage : sorted) joined.add(stage.toString());
            u.setPlantStages(joined.toString()); u.setPlantStage(sorted.first());
        }
    }
    public static Map<String,Object> fields(UserEntity u) {
        Map<String,Object> fields = new HashMap<>();
        fields.put("plantLine", line(u));
        fields.put("plantStages", new ArrayList<>(stages(u)));
        fields.put("plantStage", stages(u).isEmpty() ? null : stages(u).first());
        return fields;
    }
    public static String label(UserEntity u) {
        List<Integer> list = new ArrayList<>(stages(u));
        String prefix = "Line " + line(u) + " · ";
        if (list.isEmpty()) return prefix + "all stages";
        if (list.size() == 1) return prefix + "Stage " + list.get(0);
        StringJoiner ranges = new StringJoiner(", ");
        for (int i=0; i<list.size();) {
            int first=list.get(i), last=first; i++;
            while (i<list.size() && list.get(i)==last+1) { last++; i++; }
            ranges.add(first==last ? String.valueOf(first) : first+"–"+last);
        }
        return prefix + "Stages " + ranges;
    }
}
