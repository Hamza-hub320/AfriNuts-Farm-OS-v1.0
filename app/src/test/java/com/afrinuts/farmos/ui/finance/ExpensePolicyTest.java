package com.afrinuts.farmos.ui.finance;

import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import java.lang.reflect.Field;
import org.junit.Test;
import static org.junit.Assert.*;

public class ExpensePolicyTest {
    @Test public void validatesIntegerFcfaTaxTotal(){
        assertEquals("",ExpensePolicy.amountError(25000,0,25000));
        assertEquals("HT + VAT must equal the total.",ExpensePolicy.amountError(25000,1000,25000));
    }
    @Test public void splitMustAddExactlyToTtc(){
        assertEquals("",ExpensePolicy.splitError(300000,300000));
        assertEquals("Split parts must add up to the expense total.",ExpensePolicy.splitError(300000,299999));
    }
    @Test public void seededCategoriesHaveNoProcurementAndExpectedAccounts(){
        assertTrue(ExpensePolicy.categories().stream().noneMatch(c->c.key.toLowerCase().contains("procurement")));
        assertTrue(ExpensePolicy.categories().stream().anyMatch(c->c.key.equals("TRANSPORT_TO_BUYER")&&c.account.equals("612")));
        assertTrue(ExpensePolicy.categories().stream().anyMatch(c->c.key.equals("INSPECTION_CERTIFICATION")&&c.account.equals("632")));
    }
    @Test public void newExpenseMoneyFieldsAreIntegers(){
        for(Field field:ExpenseRecordEntity.class.getFields())if(field.getName().toLowerCase().contains("amount"))assertEquals(field.getName(),long.class,field.getType());
    }
    @Test public void submitRequiresEvidenceAndNamedOtherDescription(){
        assertEquals("Attach the receipt — required above 25,000 FCFA.",ExpensePolicy.submitError(300000,false,false,"TRANSPORT_IN","true","Fuel"));
        assertEquals("Add a plain-words description.",ExpensePolicy.submitError(18000,false,true,"OTHER","true",""));
    }
}
