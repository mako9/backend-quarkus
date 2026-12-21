package domain.service

import com.fasterxml.jackson.databind.ObjectMapper
import common.BookingStatus
import common.CancelledBy
import common.ItemCategory
import common.PageConfig
import domain.model.ItemBookingModel
import domain.model.ItemModel
import domain.model.TimeIntervalModel
import domain.model.exception.CustomBadRequestException
import domain.model.exception.CustomForbiddenException
import domain.model.exception.ErrorCode
import domain.model.sort.ItemBookingSortBy
import domain.model.sort.ItemSortBy
import infrastructure.entity.*
import io.quarkus.panache.common.Sort
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import jakarta.inject.Inject
import jakarta.persistence.EntityNotFoundException
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import testUtils.AssertUtil.assertEventually
import testUtils.AssertUtil.assertOffsetDateTimeEquals
import testUtils.EntityUtil
import testUtils.UnitTestProfile
import testUtils.mock.FileUploadMock
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.*
import kotlin.io.path.Path

@QuarkusTest
@TestProfile(UnitTestProfile::class)
class ItemServiceTest {
    @ConfigProperty(name = "app.storage.item-image.path")
    private lateinit var imagePath: String

    @Inject
    private lateinit var entityUtil: EntityUtil

    @Inject
    private lateinit var itemService: ItemService

    private lateinit var user: User
    private lateinit var requestingUser: User
    private lateinit var otherUser: User
    private lateinit var community: Community
    private lateinit var itemOne: Item
    private lateinit var itemTwo: Item
    private lateinit var itemThree: Item
    private lateinit var itemFour: Item
    private lateinit var itemBookingOne: ItemBooking
    private lateinit var itemBookingTwo: ItemBooking

    @BeforeEach
    fun beforeEach() {
        user = entityUtil.setupUser()
        requestingUser = entityUtil.setupUser()
        otherUser = entityUtil.setupUser()
        community = entityUtil.setupCommunity()
        itemOne = entityUtil.setupItem {
            it.name = "aaa"; it.communityUuid = community.uuid; it.userUuid = user.uuid; it.city =
            "aaa"; it.availableUntil = OffsetDateTime.now().plusDays(4)
        }
        itemTwo = entityUtil.setupItem {
            it.name = "bbb"; it.communityUuid = community.uuid; it.userUuid = user.uuid; it.city =
            "bbb"; it.availability =
            ObjectMapper().writeValueAsString(
                listOf(
                    TimeIntervalModel(1, 1, 60, 180)
                )
            )
        }
        itemThree = entityUtil.setupItem { it.name = "ccc"; it.communityUuid = community.uuid; it.city = "aaa" }
        itemFour = entityUtil.setupItem { it.name = "ddd"; it.communityUuid = community.uuid; it.city = "bbb" }

        itemBookingOne = entityUtil.setupItemBooking { it.itemUuid = itemThree.uuid; it.userUuid = requestingUser.uuid }
        itemBookingTwo = entityUtil.setupItemBooking {
            it.itemUuid = itemThree.uuid; it.userUuid = requestingUser.uuid; it.startAt =
            OffsetDateTime.now().plusDays(7); it.endAt = OffsetDateTime.now().plusDays(8)
        }

        Files.createDirectories(Paths.get(imagePath))
    }

    @AfterEach
    fun afterEach() {
        entityUtil.deleteAllData()
        File(imagePath).deleteRecursively()
    }

    @Test
    fun `when retrieving paginated items for specific community, then correct page of community models is returned`() {
        // inactive item should not be returned
        entityUtil.setupItem { it.name = "Not active"; it.communityUuid = community.uuid; it.isActive = false }

        val pageConfig = PageConfig()
        val communityPage =
            itemService.getItemsPageOfCommunities(listOf(community.uuid), user.uuid, pageConfig, null, null)
        assertEquals(1, communityPage.totalPages)
        assertEquals(true, communityPage.isFirstPage)
        assertEquals(true, communityPage.isLastPage)
        assertEquals(pageConfig.pageSize, communityPage.pageSize)
        assertEquals(pageConfig.pageNumber, communityPage.pageNumber)
        assertEquals(2, communityPage.content.size)
        assertEquals(ItemModel(Item.find("uuid", itemThree.uuid).singleResult()), communityPage.content.first())
        assertEquals(ItemModel(Item.find("uuid", itemFour.uuid).singleResult()), communityPage.content.last())
    }

    @Test
    fun `when retrieving paginated items for specific community with pagination and sorting, then correct page of community models is returned`() {
        val pageConfig = PageConfig(pageSize = 1, pageNumber = 1)
        val communityPage = itemService.getItemsPageOfCommunities(
            listOf(community.uuid),
            user.uuid,
            pageConfig,
            ItemSortBy.NAME,
            Sort.Direction.Descending
        )
        assertEquals(2, communityPage.totalPages)
        assertEquals(false, communityPage.isFirstPage)
        assertEquals(true, communityPage.isLastPage)
        assertEquals(pageConfig.pageSize, communityPage.pageSize)
        assertEquals(pageConfig.pageNumber, communityPage.pageNumber)
        assertEquals(1, communityPage.content.size)
        assertEquals(ItemModel(Item.find("uuid", itemThree.uuid).singleResult()), communityPage.content.first())
    }

    @Test
    fun `when retrieving my paginated items, then correct page of community models is returned`() {
        // item of different user
        entityUtil.setupItem { it.communityUuid = community.uuid }
        val pageConfig = PageConfig()
        val communityPage = itemService.getItemsPageOfUser(user.uuid, pageConfig, null, null)
        assertEquals(1, communityPage.totalPages)
        assertEquals(true, communityPage.isFirstPage)
        assertEquals(true, communityPage.isLastPage)
        assertEquals(pageConfig.pageSize, communityPage.pageSize)
        assertEquals(pageConfig.pageNumber, communityPage.pageNumber)
        assertEquals(2, communityPage.content.size)
        assertEquals(ItemModel(Item.find("uuid", itemOne.uuid).singleResult()), communityPage.content.first())
        assertEquals(ItemModel(Item.find("uuid", itemTwo.uuid).singleResult()), communityPage.content.last())
    }

    @Test
    fun `when retrieving my paginated items with pagination and sorting, then correct page of community models is returned`() {
        val pageConfig = PageConfig(pageSize = 1, pageNumber = 1)
        val communityPage =
            itemService.getItemsPageOfUser(user.uuid, pageConfig, ItemSortBy.CITY, Sort.Direction.Descending)
        assertEquals(2, communityPage.totalPages)
        assertEquals(false, communityPage.isFirstPage)
        assertEquals(true, communityPage.isLastPage)
        assertEquals(pageConfig.pageSize, communityPage.pageSize)
        assertEquals(pageConfig.pageNumber, communityPage.pageNumber)
        assertEquals(1, communityPage.content.size)
        assertEquals(ItemModel(Item.find("uuid", itemOne.uuid).singleResult()), communityPage.content.first())
    }

    @Test
    fun `when inserting item, then item is persisted and item model is returned`() {
        val itemModel = ItemModel(
            UUID.randomUUID(),
            "test",
            listOf(ItemCategory.TOOL, ItemCategory.ELECTRIC_DEVICE),
            communityUuid = community.uuid,
            userUuid = user.uuid,
            availability = listOf(TimeIntervalModel(1, 3, 60, 180)),
            description = "test"
        )
        val result = itemService.insertItem(itemModel)

        assertEquals(itemModel, result)
        assertNotNull(Item.find("uuid", itemModel.uuid).firstResult())
    }

    @Test
    fun `when updating item, then item is persisted and item model is returned`() {
        val itemModel = ItemModel(itemOne)
        itemModel.name = "updated name"
        val result = itemService.updateItem(itemModel)

        assertEquals(itemModel.name, result.name)
        val updatedItem = Item.find("uuid", itemOne.uuid).singleResult()
        assertTrue(updatedItem.updatedAt > itemOne.createdAt)
    }

    /**
     * `PATCH /api/user/item/{uuid}` rebuilds the whole row from the request body, so every column the form
     * carries has to be assigned here or it silently keeps its old value while the endpoint answers 200. Both
     * clients gained an "available until" control in plan 2d and both send that field, which made this a user
     * visible defect rather than a dormant omission: an owner extending an item past its end date got a 200,
     * and the neighbour was still refused with `DATE_EXCEEDS_AVAILABLE_UNTIL`.
     *
     * Asserted against the re-read entity rather than the returned model on purpose: `updateItem` builds its
     * response from the same in-memory instance it just edited, so a dropped assignment still shows up as the
     * new value in the response while the column keeps the old one. The response was never the evidence.
     */
    @Test
    fun `when updating an item's available-until, then the new date is persisted`() {
        val original = itemOne.availableUntil!!
        val changed = original.plusDays(41)

        val itemModel = ItemModel(itemOne)
        itemModel.availableUntil = changed
        itemService.updateItem(itemModel)

        assertOffsetDateTimeEquals(changed, Item.find("uuid", itemOne.uuid).singleResult().availableUntil)
    }

    /**
     * The same column read the other way: clearing the end date is how an owner re-opens an item for lending
     * after it ran out, so `null` has to reach the database instead of leaving the item permanently closed to
     * its neighbours.
     */
    @Test
    fun `when clearing an item's available-until, then the cleared date is persisted`() {
        assertNotNull(itemOne.availableUntil)

        val itemModel = ItemModel(itemOne)
        itemModel.availableUntil = null
        itemService.updateItem(itemModel)

        assertNull(Item.find("uuid", itemOne.uuid).singleResult().availableUntil)
    }

    @Test
    fun `when updating item of other user, then exception is thrown`() {
        val itemModel = ItemModel(itemOne)
        itemModel.userUuid = UUID.randomUUID()
        assertThrows<CustomForbiddenException>("User has no right to manipulate item: ${itemOne.uuid}") {
            itemService.updateItem(itemModel)
        }
    }

    @Test
    fun `when deleting item, then item is not persisted anymore`() {
        val itemImage = entityUtil.setupItemImage { it.itemUuid = itemOne.uuid }
        itemService.deleteItem(itemOne.uuid, user.uuid)

        assertNull(Item.find("uuid", itemOne.uuid).firstResult())
        assertNull(ItemImage.find("uuid", itemImage.uuid).firstResult())
    }

    @Test
    fun `when deleting item when not being the owner, then item is still persisted and exception is thrown`() {
        assertThrows<CustomForbiddenException>("User has no right to manipulate item: ${itemOne.uuid}") {
            itemService.deleteItem(itemOne.uuid, UUID.randomUUID())
        }

        assertNotNull(Item.find("uuid", itemOne.uuid).firstResult())
    }

    @Test
    fun `when getting image UUIDs for item, then list of UUIDs is returned`() {
        val itemImageOne = entityUtil.setupItemImage { it.itemUuid = itemOne.uuid }
        val itemImageTwo = entityUtil.setupItemImage { it.itemUuid = itemOne.uuid }
        val otherItemImage = entityUtil.setupItemImage { it.itemUuid = itemTwo.uuid }

        val result = itemService.getImageUuids(itemOne.uuid)
        assertEquals(2, result.size)
        assertTrue(result.contains(itemImageOne.uuid))
        assertTrue(result.contains(itemImageTwo.uuid))
        assertFalse(result.contains(otherItemImage.uuid))
    }

    @Test
    fun `when getting newest image UUID for items, then list of pair of UUIDs is returned`() {
        val itemImageOne = entityUtil.setupItemImage { it.itemUuid = itemOne.uuid }
        val itemImageTwo = entityUtil.setupItemImage { it.itemUuid = itemOne.uuid }
        val itemImageThree = entityUtil.setupItemImage { it.itemUuid = itemTwo.uuid }

        val result = itemService.getNewestItemImages(listOf(itemOne.uuid, itemTwo.uuid))
        assertEquals(2, result.size)
        assertFalse(result.contains(Pair(itemOne.uuid, itemImageOne.uuid)))
        assertTrue(result.contains(Pair(itemOne.uuid, itemImageTwo.uuid)))
        assertTrue(result.contains(Pair(itemTwo.uuid, itemImageThree.uuid)))
    }

    @Test
    fun `when saving image for item, then Item image entity is created`() {
        val fileUpload = FileUploadMock()

        itemService.saveItemImage(itemOne.uuid, fileUpload, user.uuid)

        val storedItemImage = ItemImage.findAll().firstResult()
        assertEquals(itemOne.uuid, storedItemImage?.itemUuid)
    }

    @Test
    fun `when saving image for item with no rights, then Item image entity is not created`() {
        val fileUpload = FileUploadMock()

        assertThrows<CustomForbiddenException> {
            itemService.saveItemImage(itemOne.uuid, fileUpload, UUID.randomUUID())
        }

        val storedItemImage = ItemImage.findAll().firstResult()
        assertNull(storedItemImage)
    }

    @Test
    fun `when getting item image, then file is returned`() {
        val file = File("$imagePath/test.jpg")
        file.createNewFile()
        val storedItemImage = entityUtil.setupItemImage { it.itemUuid = itemOne.uuid; it.path = file.path }

        val result = itemService.getItemImageFile(storedItemImage.uuid)
        assertEquals(file.path, result.path)
    }

    @Test
    fun `when deleting item image, then file does not exist anymore`() {
        val file = File("$imagePath/test.jpg")
        file.createNewFile()
        val storedItemImage = entityUtil.setupItemImage { it.itemUuid = itemOne.uuid; it.path = file.path }

        itemService.deleteItemImage(storedItemImage.uuid, user.uuid)
        assertFalse(Files.exists(Path(file.path)))
        assertNull(ItemImage.find("uuid", storedItemImage.uuid).firstResult())
    }

    @Test
    fun `when deleting image with no rights, then Item image is not deleted`() {
        val storedItemImage = entityUtil.setupItemImage { it.itemUuid = itemOne.uuid }

        assertThrows<CustomForbiddenException> {
            itemService.deleteItemImage(storedItemImage.uuid, UUID.randomUUID())
        }

        assertNotNull(ItemImage.find("uuid", storedItemImage.uuid).firstResult())
    }

    @Test
    fun `when retrieving item bookings of user, then page of item booking is returned`() {
        val page = itemService.getItemBookingsPageOfUser(requestingUser.uuid, PageConfig(), null, null)

        assertEquals(page.pageSize, 50)
        assertEquals(page.pageNumber, 0)
        assertEquals(page.isFirstPage, true)
        assertEquals(page.isLastPage, true)
        assertEquals(page.totalElements, 2)
        assertEquals(page.content.first().uuid, itemBookingTwo.uuid)
        assertEquals(page.content.last().uuid, itemBookingOne.uuid)
    }

    @Test
    fun `when retrieving item bookings of item, then page of item booking is returned`() {
        val page = itemService.getItemBookingsPageOfItem(
            itemThree.userUuid,
            itemThree.uuid,
            PageConfig(1, 1),
            ItemBookingSortBy.CREATED_AT,
            Sort.Direction.Ascending
        )

        assertEquals(page.pageSize, 1)
        assertEquals(page.pageNumber, 1)
        assertEquals(page.isFirstPage, false)
        assertEquals(page.isLastPage, true)
        assertEquals(page.totalElements, 2)
        assertEquals(page.content.first().uuid, itemBookingTwo.uuid)
    }

    @Test
    fun `when retrieving item booking, then item booking is returned`() {
        val itemBookingModel = ItemBookingModel(itemBookingOne)
        val retrievedItemBookingModel = itemService.getItemBooking(itemBookingModel.userUuid, itemBookingModel.uuid)

        assertEquals(itemBookingModel.uuid, retrievedItemBookingModel.uuid)
        assertEquals(itemBookingModel.itemUuid, retrievedItemBookingModel.itemUuid)
        assertEquals(itemBookingModel.userUuid, retrievedItemBookingModel.userUuid)
        assertOffsetDateTimeEquals(itemBookingModel.startAt, retrievedItemBookingModel.startAt)
        assertOffsetDateTimeEquals(itemBookingModel.endAt, retrievedItemBookingModel.endAt)
        assertOffsetDateTimeEquals(itemBookingModel.createdAt, retrievedItemBookingModel.createdAt)
    }

    @Test
    fun `when retrieving not existing item booking, then item booking is returned`() {
        assertThrows(EntityNotFoundException::class.java) {
            itemService.getItemBooking(UUID.randomUUID(), itemOne.uuid)
        }

        assertThrows(EntityNotFoundException::class.java) {
            itemService.getItemBooking(requestingUser.uuid, UUID.randomUUID())
        }
    }

    @Test
    fun `when booking item, then item booking is created`() {
        val itemBookingModel = itemService.bookItem(
            itemOne.uuid,
            requestingUser.uuid,
            OffsetDateTime.now(),
            OffsetDateTime.now().plusDays(2)
        )

        val storedItemBooking = ItemBooking.find("uuid", itemBookingModel.uuid).firstResult()

        assertEquals(itemBookingModel.uuid, storedItemBooking?.uuid)
        assertEquals(itemBookingModel.userUuid, storedItemBooking?.userUuid)
        assertEquals(itemBookingModel.itemUuid, storedItemBooking?.itemUuid)
        assertOffsetDateTimeEquals(itemBookingModel.startAt, storedItemBooking?.startAt)
        assertOffsetDateTimeEquals(itemBookingModel.endAt, storedItemBooking?.endAt)
        assertOffsetDateTimeEquals(itemBookingModel.createdAt, storedItemBooking?.createdAt)
        assertEquals(BookingStatus.CONFIRMED, storedItemBooking?.status)
    }

    @Test
    fun `when booking an item that needs no approval, then the owner is notified with ITEM_BOOKED`() {
        itemService.bookItem(
            itemOne.uuid,
            requestingUser.uuid,
            OffsetDateTime.now().plusDays(1),
            OffsetDateTime.now().plusDays(2)
        )

        // notification types are compared by name, so this test compiles before the enum value exists
        assertEventually("expected an ITEM_BOOKED notification for the item owner") {
            Notification.find("userUuid = ?1", user.uuid).list().any { it.type.name == "ITEM_BOOKED" }
        }
        // the confirmation still belongs to the requester, not to the owner
        assertFalse(Notification.find("userUuid = ?1", user.uuid).list().any { it.type.name == "BOOKING_CONFIRMED" })
    }

    @Test
    fun `when booking item with invalid params, then correct error is thrown`() {
        val exception = assertThrows(CustomBadRequestException::class.java) {
            itemService.bookItem(
                itemOne.uuid,
                requestingUser.uuid,
                OffsetDateTime.now().plusDays(2),
                OffsetDateTime.now()
            )
        }

        assertEquals(listOf(ErrorCode.InvalidInputParam), exception.codes)
        assertEquals(0, ItemBooking.find("itemUuid = ?1", itemOne.uuid).count())
    }

    @Test
    fun `when booking item with date which exceeds availableUntil date, then correct error is thrown`() {
        val exception = assertThrows(CustomBadRequestException::class.java) {
            itemService.bookItem(
                itemOne.uuid,
                requestingUser.uuid,
                OffsetDateTime.now().plusDays(1),
                OffsetDateTime.now().plusDays(10)
            )
        }

        assertEquals(listOf(ErrorCode.DateExceedsAvailableUntil), exception.codes)
        assertEquals(0, ItemBooking.find("itemUuid = ?1", itemOne.uuid).count())
    }

    @Test
    fun `when booking item with dates which are not in availability intervals, then correct error is thrown`() {
        val exception = assertThrows(CustomBadRequestException::class.java) {
            itemService.bookItem(
                itemTwo.uuid,
                requestingUser.uuid,
                OffsetDateTime.of(2023, 4, 17, 1, 1, 0, 0, ZoneOffset.UTC),
                OffsetDateTime.of(2023, 4, 18, 1, 20, 0, 0, ZoneOffset.UTC)
            )
        }

        assertEquals(listOf(ErrorCode.DatesNotInInterval), exception.codes)
        assertEquals(0, ItemBooking.find("itemUuid = ?1", itemTwo.uuid).count())
    }

    @Test
    fun `when booking item which is already booked, then correct error is thrown`() {
        entityUtil.setupItemBooking {
            it.itemUuid = itemOne.uuid
            it.startAt = OffsetDateTime.now()
            it.endAt = OffsetDateTime.now().plusDays(3)
            it.status = BookingStatus.CONFIRMED
        }
        val exception = assertThrows(CustomBadRequestException::class.java) {
            itemService.bookItem(
                itemOne.uuid,
                requestingUser.uuid,
                OffsetDateTime.now().plusDays(1),
                OffsetDateTime.now().plusDays(2)
            )
        }

        assertEquals(listOf(ErrorCode.ItemReserved), exception.codes)
        assertEquals(1, ItemBooking.find("itemUuid = ?1", itemOne.uuid).count())
    }

    @Test
    fun `when inserting an item without requiresApproval, then approval is required`() {
        val created = itemService.insertItem(
            ItemModel(
                uuid = UUID.randomUUID(),
                name = "ladder",
                categories = listOf(ItemCategory.OTHER),
                communityUuid = community.uuid,
                userUuid = user.uuid,
                availability = emptyList(),
                description = null
            )
        )

        assertTrue(created.requiresApproval)
        assertEquals(true, Item.find("uuid", created.uuid).firstResult()?.requiresApproval)
    }

    @Test
    fun `when booking item with requiresApproval, then booking is created with PENDING status`() {
        val item = entityUtil.setupItem {
            it.communityUuid = community.uuid
            it.userUuid = user.uuid
            it.requiresApproval = true
        }

        val itemBookingModel = itemService.bookItem(
            item.uuid,
            requestingUser.uuid,
            OffsetDateTime.now(),
            OffsetDateTime.now().plusDays(2)
        )

        val storedItemBooking = ItemBooking.find("uuid", itemBookingModel.uuid).firstResult()
        assertEquals(BookingStatus.PENDING, storedItemBooking?.status)
    }

    @Test
    fun `when booking item with pending booking overlap, then booking is still allowed`() {
        val item = entityUtil.setupItem {
            it.communityUuid = community.uuid
            it.userUuid = user.uuid
        }
        entityUtil.setupItemBooking {
            it.itemUuid = item.uuid
            it.startAt = OffsetDateTime.now()
            it.endAt = OffsetDateTime.now().plusDays(3)
            it.status = BookingStatus.PENDING
        }

        val itemBookingModel = itemService.bookItem(
            item.uuid,
            requestingUser.uuid,
            OffsetDateTime.now().plusDays(1),
            OffsetDateTime.now().plusDays(2)
        )

        val storedItemBooking = ItemBooking.find("uuid", itemBookingModel.uuid).firstResult()
        assertEquals(BookingStatus.CONFIRMED, storedItemBooking?.status)
    }

    @Test
    fun `when approving booking, then status is set to CONFIRMED`() {
        val item = entityUtil.setupItem {
            it.communityUuid = community.uuid
            it.userUuid = user.uuid
        }
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.PENDING
        }

        itemService.approveBooking(booking.uuid, user.uuid)

        val storedBooking = ItemBooking.find("uuid", booking.uuid).firstResult()
        assertEquals(BookingStatus.CONFIRMED, storedBooking?.status)
    }

    @Test
    fun `when approving a booking whose slot was already confirmed, then ITEM_RESERVED is thrown`() {
        val item = entityUtil.setupItem { it.communityUuid = community.uuid; it.userUuid = user.uuid }
        val first = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid; it.userUuid = requestingUser.uuid; it.status = BookingStatus.PENDING
            it.startAt = OffsetDateTime.now().plusDays(1); it.endAt = OffsetDateTime.now().plusDays(2)
        }
        val second = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid; it.userUuid = otherUser.uuid; it.status = BookingStatus.PENDING
            it.startAt = OffsetDateTime.now().plusDays(1); it.endAt = OffsetDateTime.now().plusDays(2)
        }

        itemService.approveBooking(first.uuid, user.uuid)

        val exception = assertThrows(CustomBadRequestException::class.java) {
            itemService.approveBooking(second.uuid, user.uuid)
        }
        assertEquals(listOf(ErrorCode.ItemReserved), exception.codes)
        // the refused request stays pending for the other requester to be declined, it is not silently lost
        assertEquals(BookingStatus.PENDING, ItemBooking.find("uuid", second.uuid).firstResult()?.status)
    }

    @Test
    fun `when approving one of two overlapping pending requests, then the other is refused`() {
        // nothing stops several neighbours asking for the same days - that arbitrating is what approval
        // is for. So the first approval must succeed, and only once it has, the rival becomes unservable.
        val item = entityUtil.setupItem { it.communityUuid = community.uuid; it.userUuid = user.uuid }
        val first = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid; it.userUuid = requestingUser.uuid; it.status = BookingStatus.PENDING
            it.startAt = OffsetDateTime.now().plusDays(1); it.endAt = OffsetDateTime.now().plusDays(2)
        }
        val rival = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid; it.userUuid = otherUser.uuid; it.status = BookingStatus.PENDING
            it.startAt = OffsetDateTime.now().plusDays(1); it.endAt = OffsetDateTime.now().plusDays(2)
        }

        assertEquals(BookingStatus.CONFIRMED, itemService.approveBooking(first.uuid, user.uuid).status)

        val exception = assertThrows(CustomBadRequestException::class.java) {
            itemService.approveBooking(rival.uuid, user.uuid)
        }
        assertEquals(listOf(ErrorCode.ItemReserved), exception.codes)
        assertEquals(BookingStatus.PENDING, ItemBooking.find("uuid", rival.uuid).firstResult()?.status)
    }

    @Test
    fun `when approving a booking with no overlap, then it becomes CONFIRMED`() {
        val item = entityUtil.setupItem { it.communityUuid = community.uuid; it.userUuid = user.uuid }
        entityUtil.setupItemBooking {
            it.itemUuid = item.uuid; it.userUuid = requestingUser.uuid; it.status = BookingStatus.CONFIRMED
            it.startAt = OffsetDateTime.now().plusDays(1); it.endAt = OffsetDateTime.now().plusDays(2)
        }
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid; it.userUuid = otherUser.uuid; it.status = BookingStatus.PENDING
            it.startAt = OffsetDateTime.now().plusDays(3); it.endAt = OffsetDateTime.now().plusDays(4)
        }

        assertEquals(BookingStatus.CONFIRMED, itemService.approveBooking(booking.uuid, user.uuid).status)
    }

    @Test
    fun `when approving a booking, then its own pending row is not counted as a conflict`() {
        val item = entityUtil.setupItem { it.communityUuid = community.uuid; it.userUuid = user.uuid }
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid; it.userUuid = requestingUser.uuid; it.status = BookingStatus.PENDING
            it.startAt = OffsetDateTime.now().plusDays(1); it.endAt = OffsetDateTime.now().plusDays(2)
        }

        assertEquals(BookingStatus.CONFIRMED, itemService.approveBooking(booking.uuid, user.uuid).status)
    }

    @Test
    fun `when approving booking as non-owner, then exception is thrown`() {
        val item = entityUtil.setupItem {
            it.communityUuid = community.uuid
            it.userUuid = user.uuid
        }
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.PENDING
        }

        assertThrows<CustomForbiddenException> {
            itemService.approveBooking(booking.uuid, requestingUser.uuid)
        }
    }

    @Test
    fun `when approving already confirmed booking, then exception is thrown`() {
        val item = entityUtil.setupItem {
            it.communityUuid = community.uuid
            it.userUuid = user.uuid
        }
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.CONFIRMED
        }

        val exception = assertThrows(CustomBadRequestException::class.java) {
            itemService.approveBooking(booking.uuid, user.uuid)
        }
        assertEquals(listOf(ErrorCode.BookingNotPending), exception.codes)
    }

    @Test
    fun `when declining booking, then status is set to DECLINED`() {
        val item = entityUtil.setupItem {
            it.communityUuid = community.uuid
            it.userUuid = user.uuid
        }
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.PENDING
        }

        itemService.declineBooking(booking.uuid, user.uuid)

        val storedBooking = ItemBooking.find("uuid", booking.uuid).firstResult()
        assertEquals(BookingStatus.DECLINED, storedBooking?.status)
    }

    @Test
    fun `when declining booking as non-owner, then exception is thrown`() {
        val item = entityUtil.setupItem {
            it.communityUuid = community.uuid
            it.userUuid = user.uuid
        }
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.PENDING
        }

        assertThrows<CustomForbiddenException> {
            itemService.declineBooking(booking.uuid, requestingUser.uuid)
        }
    }

    @Test
    fun `when cancelling booking as requester, then status is set to CANCELLED`() {
        val item = entityUtil.setupItem {
            it.communityUuid = community.uuid
            it.userUuid = user.uuid
        }
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.CONFIRMED
        }

        itemService.cancelBooking(booking.uuid, requestingUser.uuid)

        val storedBooking = ItemBooking.find("uuid", booking.uuid).firstResult()
        assertEquals(BookingStatus.CANCELLED, storedBooking?.status)
        assertEquals(CancelledBy.REQUESTER, storedBooking?.cancelledBy)
        assertNotNull(storedBooking?.cancelledAt)
    }

    @Test
    fun `when cancelling booking as owner, then status is set to CANCELLED`() {
        val item = entityUtil.setupItem {
            it.communityUuid = community.uuid
            it.userUuid = user.uuid
        }
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.CONFIRMED
        }

        itemService.cancelBooking(booking.uuid, user.uuid)

        val storedBooking = ItemBooking.find("uuid", booking.uuid).firstResult()
        assertEquals(BookingStatus.CANCELLED, storedBooking?.status)
        assertEquals(CancelledBy.OWNER, storedBooking?.cancelledBy)
    }

    @Test
    fun `when cancelling already cancelled booking, then exception is thrown`() {
        val item = entityUtil.setupItem {
            it.communityUuid = community.uuid
            it.userUuid = user.uuid
        }
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = item.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.CANCELLED
        }

        val exception = assertThrows(CustomBadRequestException::class.java) {
            itemService.cancelBooking(booking.uuid, requestingUser.uuid)
        }
        assertEquals(listOf(ErrorCode.BookingNotCancellable), exception.codes)
    }

    @Test
    fun `when returning booking as requester, then status becomes RETURNED and returnedBy is REQUESTER`() {
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = itemOne.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.CONFIRMED
            it.startAt = OffsetDateTime.now().minusDays(1)
            it.endAt = OffsetDateTime.now().plusDays(2)
        }
        val result = itemService.returnBooking(booking.uuid, requestingUser.uuid)
        assertEquals(BookingStatus.RETURNED, result.status)
        assertEquals(CancelledBy.REQUESTER, result.returnedBy)
        assertNotNull(result.returnedAt)
        assertFalse(result.isItemOwner)
    }

    @Test
    fun `when returning booking as owner, then status becomes RETURNED and returnedBy is OWNER`() {
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = itemOne.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.CONFIRMED
            it.startAt = OffsetDateTime.now().minusDays(2)
            it.endAt = OffsetDateTime.now().minusDays(1)
        }
        val result = itemService.returnBooking(booking.uuid, user.uuid)
        assertEquals(BookingStatus.RETURNED, result.status)
        assertEquals(CancelledBy.OWNER, result.returnedBy)
        assertTrue(result.isItemOwner)
    }

    @Test
    fun `when returning booking that is not CONFIRMED, then exception is thrown`() {
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = itemOne.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.CANCELLED
            it.startAt = OffsetDateTime.now().plusDays(1)
            it.endAt = OffsetDateTime.now().plusDays(2)
        }
        val exception = assertThrows(CustomBadRequestException::class.java) {
            itemService.returnBooking(booking.uuid, requestingUser.uuid)
        }
        assertEquals(listOf(ErrorCode.BookingNotReturnable), exception.codes)
    }

    // "returned" is the statement that the item is back with its owner. Before the rental has started
    // there is nothing to hand back, and the booking that was wanted is a cancelled one.
    @Test
    fun `when returning a booking whose rental has not started, then exception is thrown`() {
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = itemOne.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.CONFIRMED
            it.startAt = OffsetDateTime.now().plusDays(1)
            it.endAt = OffsetDateTime.now().plusDays(2)
        }

        val exception = assertThrows(CustomBadRequestException::class.java) {
            itemService.returnBooking(booking.uuid, requestingUser.uuid)
        }

        assertEquals(listOf(ErrorCode.BookingNotReturnable), exception.codes)
        assertEquals(BookingStatus.CONFIRMED, ItemBooking.find("uuid", booking.uuid).firstResult()!!.status)
    }

    @Test
    fun `when returning booking as unrelated user, then exception is thrown`() {
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = itemOne.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.CONFIRMED
            it.startAt = OffsetDateTime.now().minusDays(2)
            it.endAt = OffsetDateTime.now().minusDays(1)
        }
        assertThrows(CustomBadRequestException::class.java) {
            itemService.returnBooking(booking.uuid, UUID.randomUUID())
        }
    }

    @Test
    fun `when getting received bookings page as item owner, then only bookings for owned items are returned`() {
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = itemOne.uuid
            it.userUuid = requestingUser.uuid
            it.startAt = OffsetDateTime.now().plusDays(1)
            it.endAt = OffsetDateTime.now().plusDays(2)
        }
        val result = itemService.getReceivedItemBookingsPage(user.uuid, PageConfig(0, 10), null, null)
        assertTrue(result.content.any { it.uuid == booking.uuid })
        assertTrue(result.content.all { it.isItemOwner })
    }

    @Test
    fun `when getting received bookings page as non-owner, then empty page is returned`() {
        entityUtil.setupItemBooking {
            it.itemUuid = itemOne.uuid
            it.userUuid = requestingUser.uuid
            it.startAt = OffsetDateTime.now().plusDays(1)
            it.endAt = OffsetDateTime.now().plusDays(2)
        }
        val result = itemService.getReceivedItemBookingsPage(requestingUser.uuid, PageConfig(0, 10), null, null)
        assertTrue(result.content.isEmpty())
    }

    @Test
    fun `when getting booking dates for item as community member, then confirmed date ranges are returned`() {
        entityUtil.setupUserCommunityRelation {
            it.userUuid = requestingUser.uuid
            it.communityUuid = community.uuid
        }
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = itemOne.uuid
            it.userUuid = requestingUser.uuid
            it.status = BookingStatus.CONFIRMED
            it.startAt = OffsetDateTime.now().plusDays(1)
            it.endAt = OffsetDateTime.now().plusDays(3)
        }
        val result = itemService.getItemBookingDates(itemOne.uuid, requestingUser.uuid)
        assertEquals(1, result.size)
        assertOffsetDateTimeEquals(booking.startAt, result.first().first)
    }

    @Test
    fun `when getting booking as item owner, then isItemOwner is true`() {
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = itemOne.uuid
            it.userUuid = requestingUser.uuid
            it.startAt = OffsetDateTime.now().plusDays(1)
            it.endAt = OffsetDateTime.now().plusDays(2)
        }
        val result = itemService.getItemBooking(user.uuid, booking.uuid)
        assertTrue(result.isItemOwner)
    }

    @Test
    fun `when getting booking as requester, then isItemOwner is false`() {
        val booking = entityUtil.setupItemBooking {
            it.itemUuid = itemOne.uuid
            it.userUuid = requestingUser.uuid
            it.startAt = OffsetDateTime.now().plusDays(1)
            it.endAt = OffsetDateTime.now().plusDays(2)
        }
        val result = itemService.getItemBooking(requestingUser.uuid, booking.uuid)
        assertFalse(result.isItemOwner)
    }
}