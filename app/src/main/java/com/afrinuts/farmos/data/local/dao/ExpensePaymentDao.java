package com.afrinuts.farmos.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.afrinuts.farmos.data.local.entity.ExpensePaymentEntity;
import java.util.List;

@Dao
public interface ExpensePaymentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) void save(ExpensePaymentEntity payment);
    @Query("SELECT * FROM expense_payments WHERE farmId=:farm AND expenseId=:expense ORDER BY valueDate, createdAt")
    List<ExpensePaymentEntity> forExpense(long farm, String expense);
    @Query("SELECT * FROM expense_payments WHERE farmId=:farm AND id=:id LIMIT 1") ExpensePaymentEntity get(long farm,String id);
    @Query("UPDATE expense_payments SET synced=1 WHERE id=:id") void markSynced(String id);
    @Query("SELECT * FROM expense_payments WHERE farmId=:farm") List<ExpensePaymentEntity> forFarm(long farm);
    @Query("DELETE FROM expense_payments WHERE farmId=:farm AND id=:id") void deleteById(long farm, String id);
}
