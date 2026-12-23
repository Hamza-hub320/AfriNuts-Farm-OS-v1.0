package com.afrinuts.farmos.utils;

import com.google.gson.JsonObject;
import java.time.LocalDate;
import org.junit.Test;
import static org.junit.Assert.*;

public class FinanceBalanceDueTest {
    private JsonObject sale() {
        JsonObject sale=new JsonObject(), delivery=new JsonObject();
        delivery.addProperty("deliveryDate","2026-12-23");
        sale.add("delivery",delivery);
        sale.addProperty("outstanding",1500000);
        return sale;
    }
    @Test public void legacyAndAgreedTermsUseCalendarDays() {
        JsonObject s=sale();
        assertEquals(5,FinanceDisplay.balanceDueDays(s));
        assertEquals("2026-12-28",FinanceDisplay.balanceDueDate(s));
        assertEquals(0,FinanceDisplay.overdueDays(s,LocalDate.parse("2026-12-28")));
        assertEquals(1,FinanceDisplay.overdueDays(s,LocalDate.parse("2026-12-29")));
        s.addProperty("balanceDueDays",2);
        assertEquals("2026-12-25",FinanceDisplay.balanceDueDate(s));
        s.addProperty("balanceDueDays",0);
        assertEquals("2026-12-23",FinanceDisplay.balanceDueDate(s));
        s.addProperty("balanceDueDate","2027-01-01");
        assertEquals("2027-01-01",FinanceDisplay.balanceDueDate(s));
        s.remove("delivery");
        assertEquals("",FinanceDisplay.balanceDueDate(s));
    }
    @Test public void invalidTermsDefaultAndDerivedDatesRecompute() {
        JsonObject s=sale();
        for(double n:new double[]{-1,366,1.5}) {
            s.addProperty("balanceDueDays",n);
            assertEquals(5,FinanceDisplay.balanceDueDays(s));
        }
        s.addProperty("balanceDueDays",365);
        assertEquals(365,FinanceDisplay.balanceDueDays(s));
        s.addProperty("balanceDueDays",5);
        s.add("agreedBalanceDueDate",com.google.gson.JsonNull.INSTANCE);
        s.addProperty("balanceDueDate","2026-12-28");
        s.getAsJsonObject("delivery").addProperty("deliveryDate","2027-01-10");
        assertEquals("2027-01-15",FinanceDisplay.balanceDueDate(s));
    }
}
