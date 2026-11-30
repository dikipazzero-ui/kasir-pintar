package com.example.data

import android.content.Context
import com.example.R
import com.example.model.CartItem
import com.example.model.DefaultProducts
import com.example.model.PaymentChannelConfig
import com.example.model.PaymentMethod
import com.example.model.Product
import com.example.model.ProductCategory
import com.example.model.StoreSettings
import com.example.model.TransactionLineItem
import com.example.model.TransactionRecord
import com.example.model.WatermarkStyle
import com.example.util.BarcodeNormalizer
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

    fun observeStoreSettings(userId: String): Flow<StoreSettings> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/settings/store"
        emitAll(
            db.collection("users").document(uid).collection("settings").document("store")
                .snapshots()
                .map { snapshot ->
                    val parsed = if (snapshot.exists()) {
                        snapshot.toObject(
                            StoreSettings::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )
                    } else {
                        null
                    }
                    if (parsed != null) {
                        val mergedChannels = PaymentMethod.digitalChannels.map { channel ->
                            parsed.paymentChannels.firstOrNull {
                                it.method.equals(channel.code, ignoreCase = true)
                            } ?: PaymentChannelConfig(method = channel.code, enabled = true)
                        }
                        parsed.copy(
                            storeName = parsed.storeName.ifBlank { StoreSettings.DEFAULT_STORE_NAME },
                            paymentChannels = mergedChannels,
                        )
                    } else {
                        StoreSettings(userId = uid)
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                },
        )
    }

    suspend fun saveStoreSettings(userId: String, settings: StoreSettings): Result<StoreSettings> {
        val docPath = "users/$userId/settings/store"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            val cleanName = settings.storeName.trim().ifBlank { StoreSettings.DEFAULT_STORE_NAME }.take(80)
            val cleanAddress = settings.storeAddress.trim().take(160)
            val cleanWa = settings.storeWhatsapp.trim().take(32)
            val cleanStyle = WatermarkStyle.fromRaw(settings.watermarkStyle).name
            val cleanLabel = settings.watermarkBankLabel.trim().take(60)
            val channelsList = PaymentMethod.digitalChannels.map { channel ->
                val src = settings.channelFor(channel)
                mapOf(
                    "method" to channel.code,
                    "enabled" to src.enabled,
                    "accountName" to src.accountName.trim().take(80),
                    "accountNumber" to src.accountNumber.trim().take(48),
                    "qrPayload" to src.qrPayload.trim().take(2048),
                    "qrImageBase64" to src.qrImageBase64.take(200_000),
                )
            }

            val docRef = db.collection("users").document(uid).collection("settings").document("store")
            val existingSnap = docRef.get().await()
            if (!existingSnap.exists()) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "storeName" to cleanName,
                        "storeAddress" to cleanAddress,
                        "storeWhatsapp" to cleanWa,
                        "watermarkStyle" to cleanStyle,
                        "watermarkBankLabel" to cleanLabel,
                        "paymentChannels" to channelsList,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "storeName" to cleanName,
                        "storeAddress" to cleanAddress,
                        "storeWhatsapp" to cleanWa,
                        "watermarkStyle" to cleanStyle,
                        "watermarkBankLabel" to cleanLabel,
                        "paymentChannels" to channelsList,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }

            Result.success(
                settings.copy(
                    userId = uid,
                    storeName = cleanName,
                    storeAddress = cleanAddress,
                    storeWhatsapp = cleanWa,
                    watermarkStyle = cleanStyle,
                    watermarkBankLabel = cleanLabel,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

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
                            "stock" to sample.stock,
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
                            "stock" to sample.stock,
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
                            "stock" to sample.stock,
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
        stock: Long,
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
            require(stock in 0L..1_000_000L) { "Stok barang harus antara 0 dan 1.000.000." }

            val colRef = db.collection("users").document(uid).collection("products")
            if (existingProductId.isNullOrBlank()) {
                val docRef = colRef.document()
                docPath = docRef.path
                val payload = mapOf(
                    "userId" to uid,
                    "barcode" to cleanBarcode,
                    "name" to cleanName,
                    "price" to price,
                    "stock" to stock,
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
                        stock = stock,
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
                        "stock" to stock,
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
                        stock = stock,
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

    suspend fun adjustProductStock(
        userId: String,
        productId: String,
        currentStock: Long,
        delta: Long,
    ): Result<Long> {
        var docPath = "users/$userId/products/$productId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            require(productId.isNotBlank()) { "Product ID must not be blank" }
            val nextStock = (currentStock + delta).coerceIn(0L, 1_000_000L)
            val docRef = db.collection("users").document(uid).collection("products").document(productId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "stock" to nextStock,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(nextStock)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun setProductStock(
        userId: String,
        productId: String,
        newStock: Long,
    ): Result<Long> {
        var docPath = "users/$userId/products/$productId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            require(productId.isNotBlank()) { "Product ID must not be blank" }
            val clampedStock = newStock.coerceIn(0L, 1_000_000L)
            val docRef = db.collection("users").document(uid).collection("products").document(productId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "stock" to clampedStock,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(clampedStock)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun findProductByBarcodeFallback(
        userId: String,
        rawBarcode: String,
    ): Product? = try {
        val uid = requireUserId()
        if (uid != userId) return null
        val snapshot = db.collection("users").document(uid).collection("products").get().await()
        snapshot.toObjects(Product::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .firstOrNull { BarcodeNormalizer.matches(it.barcode, rawBarcode) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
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
        paymentMethod: PaymentMethod,
        paymentAccountInfo: String,
        productStocksById: Map<String, Long>,
    ): Result<TransactionRecord> {
        var docPath = "users/$userId/transactions"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            require(items.isNotEmpty() && items.size <= 200) { "Jumlah item harus 1–200." }
            require(subtotal in 0L..1_000_000_000L) { "Subtotal tidak valid." }
            require(discount in 0L..subtotal) { "Diskon melebihi subtotal." }
            require(total == subtotal - discount) { "Perhitungan total tidak konsisten." }
            require(cash in total..1_000_000_000L) { "Nominal pembayaran kurang dari total tagihan." }
            require(change == cash - total) { "Perhitungan kembalian tidak konsisten." }

            val userDoc = db.collection("users").document(uid)
            val docRef = userDoc.collection("transactions").document()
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

            val cleanAccountInfo = paymentAccountInfo.trim().take(120)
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
                "paymentMethod" to paymentMethod.code,
                "paymentChannelLabel" to paymentMethod.label,
                "paymentAccountInfo" to cleanAccountInfo,
                "createdAt" to FieldValue.serverTimestamp(),
            )

            val batch = db.batch()
            batch.set(docRef, payload)
            items.forEach { item ->
                val existingStock = productStocksById[item.productId]
                if (existingStock != null && item.productId.isNotBlank()) {
                    val nextStock = (existingStock - item.qty.toLong()).coerceIn(0L, 1_000_000L)
                    batch.update(
                        userDoc.collection("products").document(item.productId),
                        mapOf(
                            "stock" to nextStock,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }
            batch.commit().await()

            val domainItems = items.map {
                TransactionLineItem(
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
                    paymentMethod = paymentMethod.code,
                    paymentChannelLabel = paymentMethod.label,
                    paymentAccountInfo = cleanAccountInfo,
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
