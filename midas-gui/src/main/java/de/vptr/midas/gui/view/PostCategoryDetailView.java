package de.vptr.midas.gui.view;

import java.time.format.DateTimeFormatter;
import java.util.Objects;

import jakarta.annotation.Nullable;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.Route;

import de.vptr.midas.gui.dto.PostCategoryResponseDto;
import de.vptr.midas.gui.dto.PostResponseDto;
import de.vptr.midas.gui.service.PostCategoryService;
import de.vptr.midas.gui.service.PostService;
import de.vptr.midas.gui.util.LoadOrder;
import de.vptr.midas.gui.util.LogSanitizer;
import de.vptr.midas.gui.util.MidasErrorHandler;
import de.vptr.midas.gui.util.NotificationUtil;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/** Detail view for a single post category. */
@Route(value = "categories", layout = MainLayout.class)
public class PostCategoryDetailView extends AbstractAuthenticatedParameterView {

    private static final Logger LOG = Logger.getLogger(PostCategoryDetailView.class);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Inject
    transient PostCategoryService categoryService;

    @Inject
    transient PostService postService;

    @Nullable
    private Grid<PostResponseDto> postGrid;
    @Nullable
    private H2 header;
    @Nullable
    private transient PostCategoryResponseDto category;

    private final LoadOrder categoryLoads = new LoadOrder();

    @Override
    protected void onBeforeEnterAuthenticated(final BeforeEnterEvent event) {
        this.removeAll();
        this.categoryLoads.overtakeAll();
        if (this.identifier != null) {
            this.resolveCategoryAsync(this.identifier);
        }
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Case-insensitive display-name lookup in UI view")
    private void resolveCategoryAsync(final String identifier) {
        LOG.infof("Resolving category for identifier: %s", LogSanitizer.sanitize(identifier));

        this.loadLatestAsync(this.categoryLoads, () -> {
            final var opt = this.categoryService.getCategoryById(identifier);
            if (opt.isPresent()) {
                return opt.get();
            }

            final var allCategories = this.categoryService.getAllCategories();
            return allCategories.stream().filter(cat -> cat.getName().equalsIgnoreCase(identifier)).findFirst()
                    .orElse(null);
        }, resolvedCategory -> {
            if (resolvedCategory == null) {
                NotificationUtil.showError("Category not found");
                this.getUI().ifPresent(ui -> ui.navigate(PostCategoryView.class));
                return;
            }
            this.category = resolvedCategory;
            this.buildUi();
            this.loadPostsAsync();
        });
    }

    private void buildUi() {
        this.removeAll();

        final var backButton = new Button("← Back to Categories",
                ignore -> this.getUI().ifPresent(ui -> ui.navigate(PostCategoryView.class)));
        backButton.addThemeVariants(ButtonVariant.LUMO_TERTIARY);

        this.header = new H2(Objects.requireNonNull(this.category).getName());
        this.createPostGrid();

        this.add(backButton, this.header, Objects.requireNonNull(this.postGrid));
    }

    private void createPostGrid() {
        final var g = new Grid<>(PostResponseDto.class, false);
        g.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);
        g.setSizeFull();

        g.addComponentColumn(post -> {
            final var titleButton = new Button(post.getTitle(),
                    ignore -> this.getUI().ifPresent(ui -> ui.navigate("posts/" + post.getPublicId())));
            titleButton.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
            return titleButton;
        }).setHeader("Title").setFlexGrow(3);

        g.addColumn(PostResponseDto::getUsername).setHeader("Author").setFlexGrow(1);

        g.addColumn(post -> {
            final var created = post.getCreated();
            return created != null ? created.format(DATE_FORMATTER) : "";
        }).setHeader("Date").setFlexGrow(1);

        g.setPageSize(20);

        this.postGrid = g;
    }

    private void loadPostsAsync() {
        final var cat = Objects.requireNonNull(this.category);
        final var grid = Objects.requireNonNull(this.postGrid);
        LOG.infof("Loading posts for category: %s", LogSanitizer.sanitize(cat.getName()));

        this.loadLatestAsync(this.categoryLoads, () -> this.postService.getPostsByCategory(cat.getPublicId()),
                posts -> {
                    LOG.infof("Successfully loaded %s posts", posts.size());
                    grid.setItems(posts);
                }, throwable -> {
                    grid.setEmptyStateText("Posts could not be loaded.");
                    MidasErrorHandler.handleInUiContext(throwable);
                });
    }
}
