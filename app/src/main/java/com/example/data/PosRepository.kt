package com.example.data

import android.content.Context
import com.example.R
import com.example.model.CartItem
import com.example.model.DefaultProducts
import com.example.model.Product
import com.example.model.ProductCategory
import com.example.model.TransactionRecord
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class PosRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeProducts(userId: String): Flow<List<Product>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/products"
        emitAll(
            db.collection("users").document(uid).collection("products")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Product::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    fun observeTransactions(userId: String): Flow<List<TransactionRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/transactions"
        emitAll(
            db.collection("users").document(uid).collection("transactions")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TransactionRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    suspend fun ensureDefaultProductsSeededIfFirstLogin(userId: String): Result<Unit> {
        val profilePath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            val userDocRef = db.collection("users").document(uid)
            val snapshot = userDocRef.get().await()
            if (!snapshot.exists()) {
                val batch = db.batch()
                batch.set(
                    userDocRef,
                    mapOf(
                        "userId" to uid,
                        "seededDefaults" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                DefaultProducts.list.forEach { sample ->
                    val prodRef = userDocRef.collection("products").document(sample.docId)
                    batch.set(
                        prodRef,
                        mapOf(
                            "userId" to uid,
                            "barcode" to sample.barcode,
                            "name" to sample.name,
                            "price" to sample.price,
                            "category" to sample.category.label,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, profilePath)
            Result.failure(e)
        }
    }

    suspend fun resetSampleProducts(userId: String): Result<Unit> {
        val basePath = "users/$userId/products"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            val userDocRef = db.collection("users").document(uid)
            val existingProfile = userDocRef.get().await()
            val batch = db.batch()

            if (!existingProfile.exists()) {
                batch.set(
                    userDocRef,
                    mapOf(
                        "userId" to uid,
                        "seededDefaults" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            } else {
                batch.update(
                    userDocRef,
                    mapOf(
                        "seededDefaults" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            DefaultProducts.list.forEach { sample ->
                val prodRef = userDocRef.collection("products").document(sample.docId)
                val existingDoc = prodRef.get().await()
                if (existingDoc.exists()) {
                    batch.update(
                        prodRef,
                        mapOf(
                            "barcode" to sample.barcode,
                            "name" to sample.name,
                            "price" to sample.price,
                            "category" to sample.category.label,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                } else {
                    batch.set(
                        prodRef,
                        mapOf(
                            "userId" to uid,
                            "barcode" to sample.barcode,
                            "name" to sample.name,
                            "price" to sample.price,
                            "category" to sample.category.label,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, basePath)
            Result.failure(e)
        }
    }

    suspend fun saveProduct(
        userId: String,
        existingProductId: String?,
        barcode: String,
        name: String,
        price: Long,
        category: ProductCategory,
    ): Result<Product> {
        val cleanBarcode = barcode.trim()
        val cleanName = name.trim()
        val productsCollection = "users/$userId/products"
        var docPath = productsCollection

        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            require(cleanBarcode.length in 1..64) { "Kode barcode harus 1–64 karakter." }
            require(cleanName.length in 1..120) { "Nama produk harus 1–120 karakter." }
            require(price in 0L..1_000_000_000L) { "Harga jual harus antara Rp 0 dan Rp 1.000.000.000." }

            val colRef = db.collection("users").document(uid).collection("products")
            if (existingProductId.isNullOrBlank()) {
                val docRef = colRef.document()
                docPath = docRef.path
                val payload = mapOf(
                    "userId" to uid,
                    "barcode" to cleanBarcode,
                    "name" to cleanName,
                    "price" to price,
                    "category" to category.label,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
                Result.success(
                    Product(
                        id = docRef.id,
                        userId = uid,
                        barcode = cleanBarcode,
                        name = cleanName,
                        price = price,
                        category = category.label,
                    ),
                )
            } else {
                val docRef = colRef.document(existingProductId)
                docPath = docRef.path
                docRef.update(
                    mapOf(
                        "barcode" to cleanBarcode,
                        "name" to cleanName,
                        "price" to price,
                        "category" to category.label,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
                Result.success(
                    Product(
                        id = existingProductId,
                        userId = uid,
                        barcode = cleanBarcode,
                        name = cleanName,
                        price = price,
                        category = category.label,
                    ),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val op = if (existingProductId.isNullOrBlank()) OperationType.CREATE else OperationType.UPDATE
            handleFirestoreError(e, op, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProduct(userId: String, productId: String): Result<Unit> {
        var docPath = "users/$userId/products/$productId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            require(productId.isNotBlank()) { "Product ID must not be blank" }
            val docRef = db.collection("users").document(uid).collection("products").document(productId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun completeTransaction(
        userId: String,
        receiptCode: String,
        dateFormatted: String,
        dayKey: String,
        items: List<CartItem>,
        subtotal: Long,
        discount: Long,
        total: Long,
        cash: Long,
        change: Long,
    ): Result<TransactionRecord> {
        var docPath = "users/$userId/transactions"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            require(items.isNotEmpty() && items.size <= 200) { "Jumlah item harus 1–200." }
            require(subtotal in 0L..1_000_000_000L) { "Subtotal tidak valid." }
            require(discount in 0L..subtotal) { "Diskon melebihi subtotal." }
            require(total == subtotal - discount) { "Perhitungan total tidak konsisten." }
            require(cash in total..1_000_000_000L) { "Uang tunai kurang dari total tagihan." }
            require(change == cash - total) { "Perhitungan kembalian tidak konsisten." }

            val docRef = db.collection("users").document(uid).collection("transactions").document()
            docPath = docRef.path

            val lineMaps = items.map { item ->
                mapOf(
                    "productId" to item.productId,
                    "barcode" to item.barcode,
                    "name" to item.name,
                    "price" to item.price,
                    "qty" to item.qty.toLong(),
                )
            }

            val payload = mapOf(
                "userId" to uid,
                "receiptCode" to receiptCode,
                "dateFormatted" to dateFormatted,
                "dayKey" to dayKey,
                "items" to lineMaps,
                "subtotal" to subtotal,
                "discount" to discount,
                "total" to total,
                "cash" to cash,
                "change" to change,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()

            val domainItems = items.map {
                com.example.model.TransactionLineItem(
                    productId = it.productId,
                    barcode = it.barcode,
                    name = it.name,
                    price = it.price,
                    qty = it.qty.toLong(),
                )
            }
            Result.success(
                TransactionRecord(
                    id = docRef.id,
                    userId = uid,
                    receiptCode = receiptCode,
                    dateFormatted = dateFormatted,
                    dayKey = dayKey,
                    items = domainItems,
                    subtotal = subtotal,
                    discount = discount,
                    total = total,
                    cash = cash,
                    change = change,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAllTransactions(userId: String, transactionIds: List<String>): Result<Unit> {
        val basePath = "users/$userId/transactions"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            if (transactionIds.isEmpty()) return Result.success(Unit)
            val colRef = db.collection("users").document(uid).collection("transactions")
            transactionIds.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { txId ->
                    if (txId.isNotBlank()) {
                        batch.delete(colRef.document(txId))
                    }
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, basePath)
            Result.failure(e)
        }
    }
}
