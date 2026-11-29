package com.lil.safetagv2reviewservice.service;

import feign.FeignException;
import feign.Request;
import feign.Response;
import com.lil.safetagv2reviewservice.client.RppsClient;
import com.lil.safetagv2reviewservice.domain.ReviewStatus;
import com.lil.safetagv2reviewservice.domain.TagCategory;
import com.lil.safetagv2reviewservice.domain.TagVote;
import com.lil.safetagv2reviewservice.entity.Review;
import com.lil.safetagv2reviewservice.entity.ReviewTag;
import com.lil.safetagv2reviewservice.exception.ResourceNotFoundException;
import com.lil.safetagv2reviewservice.models.PublicReviewResponseDTO;
import com.lil.safetagv2reviewservice.models.ReviewCreateDTO;
import com.lil.safetagv2reviewservice.models.ReviewResponseDTO;
import com.lil.safetagv2reviewservice.repository.ReviewRepository;
import com.lil.safetagv2reviewservice.repository.ReviewTagRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    @Mock
    private ReviewRepository reviewRepository;

    @Mock
    private ReviewTagRepository reviewTagRepository;

    @Mock
    private com.lil.safetagv2reviewservice.client.UserClient userClient;

    @Mock
    private com.lil.safetagv2reviewservice.client.ModerationClient moderationClient;

    @Mock
    private RppsClient rppsClient;

    @InjectMocks
    private ReviewService reviewService;
    @Mock
    private com.lil.safetagv2reviewservice.mapper.ReviewMapper reviewMapper;

    @Test
    void createReview_ShouldSetReviewInTagsAndSave() {
        // Arrange
        UUID userId = UUID.randomUUID();
        ReviewCreateDTO dto = new ReviewCreateDTO(
                "12345678910",
                userId,
                List.of(),
                "Un commentaire tout à fait correct",
                false,
                List.of(),
                List.of()
        );

        ReviewTag tag1 = new ReviewTag();
        ReviewTag tag2 = new ReviewTag();

        Review review = new Review();
        review.setRppsId("12345678910");
        review.setComment("Un commentaire tout à fait correct");
        review.setTags(List.of(tag1, tag2));

        ReviewResponseDTO expectedResponse = new ReviewResponseDTO(
                UUID.randomUUID(),
                "12345678910",
                userId,
                List.of(),
                "Un commentaire tout à fait correct",
                false,
                List.of(),
                List.of(), // tags
                LocalDateTime.now(),
                ReviewStatus.APPROVED
        );

        when(reviewMapper.toEntity(dto)).thenReturn(review);
        when(reviewRepository.existsByUserIdAndRppsId(userId, "12345678910")).thenReturn(false);
        when(userClient.userExists(userId)).thenReturn(true);
        when(moderationClient.moderateComment(anyString())).thenReturn(ReviewStatus.APPROVED);
        when(reviewRepository.save(any(Review.class))).thenReturn(review);
        when(reviewMapper.toResponseDTO(review)).thenReturn(expectedResponse);

        // Act
        ReviewResponseDTO result = reviewService.createReview(dto, userId);

        // Assert
        assertNotNull(result);
        assertEquals(expectedResponse, result);
        verify(reviewRepository).save(review);
    }

    @Test
    void createReview_ShouldReturnNotFound_WhenPractitionerDoesNotExist() {
        UUID userId = UUID.randomUUID();
        String rppsId = "12345678910";
        ReviewCreateDTO dto = new ReviewCreateDTO(
                rppsId,
                userId,
                List.of(),
                "Un commentaire tout à fait correct",
                true,
                List.of(),
                List.of()
        );
        Review review = new Review();
        review.setRppsId(rppsId);

        when(reviewMapper.toEntity(dto)).thenReturn(review);
        when(reviewRepository.existsByUserIdAndRppsId(userId, rppsId)).thenReturn(false);
        when(rppsClient.getPractitionerByRpps(rppsId))
                .thenThrow(practitionerNotFoundException());

        ResourceNotFoundException exception = assertThrows(
                ResourceNotFoundException.class,
                () -> reviewService.createReview(dto, userId)
        );

        assertEquals("Le praticien RPPS " + rppsId + " est introuvable.", exception.getMessage());
        verify(reviewRepository, never()).save(any(Review.class));
    }

    private FeignException.NotFound practitionerNotFoundException() {
        Request request = Request.create(
                Request.HttpMethod.GET,
                "http://rpps-service/api/v1/practitioners/12345678910",
                Map.of(),
                null,
                StandardCharsets.UTF_8,
                null
        );
        Response response = Response.builder()
                .status(404)
                .reason("Not Found")
                .request(request)
                .headers(Map.of())
                .build();
        return (FeignException.NotFound) FeignException.errorStatus(
                "RppsClient#getPractitionerByRpps",
                response
        );
    }

    @Test
    void getReviewById_ShouldReturnReview_WhenFound() {
        // Arrange
        UUID reviewId = java.util.UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
        Review review = new Review();
        review.setId(reviewId);

        when(reviewRepository.findById(reviewId)).thenReturn(Optional.of(review));

        // Act
        Review foundReview = reviewService.getReviewById(reviewId);

        // Assert
        assertNotNull(foundReview);
        assertEquals(reviewId, foundReview.getId());
        verify(reviewRepository, times(1)).findById(reviewId);
    }

    @Test
    void getReviewById_ShouldThrowException_WhenNotFound() {
        // Arrange
        UUID reviewId = java.util.UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
        when(reviewRepository.findById(reviewId)).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(ResourceNotFoundException.class, () -> reviewService.getReviewById(reviewId));
        verify(reviewRepository, times(1)).findById(reviewId);
    }

    @Test
    void getPublicReviewsByRppsId_ShouldReturnApprovedReviewsWithoutUserDetails() {
        String rppsId = "12345678910";
        ReviewResponseDTO review = new ReviewResponseDTO(
                UUID.randomUUID(),
                rppsId,
                UUID.randomUUID(),
                List.of(UUID.randomUUID()),
                "Un commentaire approuvé",
                false,
                List.of(),
                List.of(),
                LocalDateTime.now(),
                ReviewStatus.APPROVED
        );
        when(reviewRepository.findByRppsIdAndStatus(
                eq(rppsId),
                eq(ReviewStatus.APPROVED),
                any(Pageable.class)
        )).thenReturn(new PageImpl<>(List.of(review), PageRequest.of(0, 10), 1));

        var result = reviewService.getPublicReviewsByRppsId(rppsId, 0, 10);

        assertEquals(1, result.getTotalElements());
        PublicReviewResponseDTO publicReview = result.getContent().get(0);
        assertEquals(review.id(), publicReview.id());
        assertEquals(review.comment(), publicReview.comment());
        verify(reviewRepository).findByRppsIdAndStatus(
                eq(rppsId),
                eq(ReviewStatus.APPROVED),
                any(Pageable.class)
        );
    }

    @Test
    void getPractitionerStats_ShouldCalculateCorrectPercentages() {
        // Arrange
        String rppsId = "12345678910";

        // Utilisation dynamique des vraies valeurs de l'enum
        TagCategory category1 = TagCategory.values()[0];
        TagCategory category2 = TagCategory.values()[1];

        // Catégorie 1 : 2 positifs sur 3 = 66.666... arrondi à 66.7
        ReviewTag tag1 = new ReviewTag();
        tag1.setCategory(category1);
        tag1.setVote(TagVote.POSITIVE);
        ReviewTag tag2 = new ReviewTag();
        tag2.setCategory(category1);
        tag2.setVote(TagVote.POSITIVE);
        ReviewTag tag3 = new ReviewTag();
        tag3.setCategory(category1);
        tag3.setVote(TagVote.NEGATIVE);

        // Catégorie 2 : 0 positif sur 1 = 0.0
        ReviewTag tag4 = new ReviewTag();
        tag4.setCategory(category2);
        tag4.setVote(TagVote.NEGATIVE);

        when(reviewTagRepository.findByReview_RppsId(rppsId)).thenReturn(List.of(tag1, tag2, tag3, tag4));

        // Act
        Map<TagCategory, Double> stats = reviewService.getPractitionerStats(rppsId);

        // Assert
        assertNotNull(stats);
        assertEquals(2, stats.size());
        assertEquals(66.7, stats.get(category1));
        assertEquals(0.0, stats.get(category2));

        verify(reviewTagRepository, times(1)).findByReview_RppsId(rppsId);
    }


    @Test
    void getReviewsByRppsId_ShouldReturnPagedReviews() {
        // Arrange
        String rppsId = "12345678910";
        int page = 0;
        int size = 10;

        // On simule une page contenant 1 avis
        org.springframework.data.domain.Page<Review> expectedPage =
                new org.springframework.data.domain.PageImpl<>(List.of(new Review()));

        // On vérifie que le repository est appelé avec n'importe quel objet Pageable

    }

}