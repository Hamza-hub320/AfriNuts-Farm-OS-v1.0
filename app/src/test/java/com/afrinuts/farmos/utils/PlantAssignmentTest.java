package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.UserEntity;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class PlantAssignmentTest {
    private UserEntity operator() { return new UserEntity("", UserEntity.UserRole.OPERATOR, "", "", ""); }
    @Test public void legacyAndExplicitAllRemainDistinct() {
        UserEntity u=operator();
        PlantAssignment.read(u,null,null,7L);
        assertEquals(1,PlantAssignment.line(u));
        assertTrue(PlantAssignment.allows(u,7));
        assertFalse(PlantAssignment.allows(u,8));
        PlantAssignment.read(u,null,null,1L);
        assertFalse(PlantAssignment.allows(u,2));
        PlantAssignment.read(u,1L,Collections.emptyList(),7L);
        for(int i=2;i<=9;i++) assertTrue(PlantAssignment.allows(u,i));
        assertFalse(PlantAssignment.allows(u,1));
        assertEquals("Line 1 · all stages",PlantAssignment.label(u));
    }
    @Test public void selectionRoundTripsAndKeepsLegacyFirst() {
        UserEntity u=operator();
        PlantAssignment.set(u,1,Arrays.asList(8,7,7,1,10));
        assertEquals(Integer.valueOf(7),u.getPlantStage());
        assertEquals("Line 1 · Stages 7–8",PlantAssignment.label(u));
        Map<String,Object> fields=PlantAssignment.fields(u);
        UserEntity copy=operator();
        PlantAssignment.read(copy,fields.get("plantLine"),fields.get("plantStages"),fields.get("plantStage"));
        assertEquals(PlantAssignment.stages(u),PlantAssignment.stages(copy));
        assertFalse(PlantAssignment.allows(copy,9));
        assertFalse(PlantAssignment.allows(null,2));
    }
    @Test public void stagingAndSeparateLinesAreScoped() {
        UserEntity u=operator();
        PlantAssignment.set(u,1,Collections.emptyList());
        assertTrue(PlantAssignment.allows(u,2));
        PlantAssignment.set(u,1,Collections.singleton(7));
        assertFalse(PlantAssignment.allows(u,2));
        assertTrue(PlantAssignment.allows(u,7));
        assertFalse(PlantAssignment.allows(u,8));
        assertEquals("Line 1 · Stage 7",PlantAssignment.label(u));
        PlantAssignment.set(u,2,Collections.emptyList());
        assertFalse(PlantAssignment.allows(u,7));
    }
}
