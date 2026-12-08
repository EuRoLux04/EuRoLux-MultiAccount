package com.eurolux.desktop;

import com.eurolux.desktop.ipc.IpcService;
import com.eurolux.desktop.ui.AccountRow;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.stage.Stage;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Root JavaFX window of the desktop application.
 *
 * <p>This is a UI skeleton: account launching, tiling and IPC are placeholders
 * wired to the status bar until the later stages are implemented.
 */
public final class EuRoLuxApp extends Application {
	private static final String APP_TITLE = "EuRoLux MultiAccount";
	private static final double MIN_WIDTH = 1100;
	private static final double MIN_HEIGHT = 700;
	private static final String DEFAULT_GAME_DIR =
			"C:\\Users\\Алексей\\AppData\\Roaming\\.tlauncher\\game";

	private final IpcService ipcService = new IpcService();
	private final IpcService.StatusListener statusListener = this::onIpcStatus;
	private final ObservableList<AccountRow> accounts = FXCollections.observableArrayList(
			new AccountRow("account-1", "Аккаунт 1", false),
			new AccountRow("account-2", "Аккаунт 2", false),
			new AccountRow("account-3", "Аккаунт 3", false),
			new AccountRow("account-4", "Аккаунт 4", false)
	);

	private final Label accountsHeader = new Label();
	private final Label statusLabel = new Label("Готово");
	private final Label ipcLabel = new Label("IPC: не подключено");
	private final Label fpsLabel = new Label("0 fps");
	private final TextField gameDirField = new TextField(DEFAULT_GAME_DIR);
	private final Map<String, Label> tileStateLabels = new HashMap<>();

	private Stage stage;

	@Override
	public void start(Stage primaryStage) {
		this.stage = primaryStage;

		BorderPane root = new BorderPane();
		root.getStyleClass().add("root-pane");
		root.setTop(buildToolbar());
		root.setLeft(buildSidebar());
		root.setCenter(buildWorkspace());
		root.setBottom(buildStatusBar());

		Scene scene = new Scene(root, 1280, 800);
		var stylesheet = EuRoLuxApp.class.getResource("/com/eurolux/desktop/app.css");
		if (stylesheet != null) {
			scene.getStylesheets().add(stylesheet.toExternalForm());
		}

		primaryStage.setTitle(APP_TITLE);
		primaryStage.setMinWidth(MIN_WIDTH);
		primaryStage.setMinHeight(MIN_HEIGHT);
		primaryStage.setScene(scene);
		primaryStage.show();

		ipcService.addStatusListener(statusListener);
		updateAccountsHeader();
	}

	@Override
	public void stop() {
		ipcService.removeStatusListener(statusListener);
		ipcService.stop();
	}

	private Node buildToolbar() {
		Button addAccount = new Button("Добавить аккаунт");
		Button startSelected = new Button("Запустить");
		Button startAll = new Button("Запустить все");
		ToggleButton broadcast = new ToggleButton("Broadcast");
		Button stopButton = new Button("СТОП ВСЕ");
		stopButton.getStyleClass().add("danger-button");

		addAccount.setTooltip(new Tooltip("Добавить новый аккаунт"));
		broadcast.setTooltip(new Tooltip("Отправлять команды всем аккаунтам"));
		stopButton.setTooltip(new Tooltip("Аварийная остановка всех аккаунтов"));
		gameDirField.setPrefColumnCount(24);
		gameDirField.setTooltip(new Tooltip(
				"Каталог игры. Поддерживается {account} для отдельного каталога на аккаунт."));
		Label gameDirLabel = new Label("Game dir:");

		addAccount.setOnAction(event -> showNotImplemented("Добавление аккаунта"));
		startSelected.setOnAction(event -> startAccounts(
				accounts.stream().filter(AccountRow::selected).toList()));
		startAll.setOnAction(event -> startAccounts(List.copyOf(accounts)));
		broadcast.setOnAction(event -> setStatus(broadcast.isSelected()
				? "Broadcast включён — команды будут отправлены всем аккаунтам"
				: "Broadcast выключен"));
		stopButton.setOnAction(event -> triggerEmergencyStop());

		Region spacer = new Region();
		HBox.setHgrow(spacer, Priority.ALWAYS);

		HBox toolbar = new HBox(8, addAccount, startSelected, startAll, broadcast,
				gameDirLabel, gameDirField, spacer, stopButton);
		toolbar.getStyleClass().add("toolbar");
		toolbar.setAlignment(Pos.CENTER_LEFT);
		return toolbar;
	}

	private Node buildSidebar() {
		accountsHeader.getStyleClass().add("sidebar-header");

		ListView<AccountRow> accountList = new ListView<>(accounts);
		accountList.getStyleClass().add("account-list");
		accountList.setCellFactory(view -> new AccountCell());
		accountList.setPlaceholder(new Label("Нет аккаунтов"));
		VBox.setVgrow(accountList, Priority.ALWAYS);

		VBox sidebar = new VBox(accountsHeader, accountList);
		sidebar.getStyleClass().add("sidebar");
		sidebar.setPrefWidth(250);
		sidebar.setMinWidth(220);
		return sidebar;
	}

	private Node buildWorkspace() {
		TilePane tiles = new TilePane();
		tiles.getStyleClass().add("tile-pane");
		tiles.setPadding(new Insets(16));
		tiles.setHgap(16);
		tiles.setVgap(16);
		tiles.setPrefColumns(2);
		tiles.setTileAlignment(Pos.TOP_LEFT);
		for (AccountRow account : accounts) {
			tiles.getChildren().add(createAccountTile(account));
		}

		ScrollPane scroll = new ScrollPane(tiles);
		scroll.getStyleClass().add("workspace");
		scroll.setFitToWidth(true);
		scroll.setFitToHeight(true);
		scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
		return scroll;
	}

	private Node createAccountTile(AccountRow account) {
		Label title = new Label(account.displayName());
		title.getStyleClass().add("tile-title");
		Label state = new Label("не запущен");
		state.getStyleClass().add("tile-state");
		tileStateLabels.put(account.id(), state);

		Region headerSpacer = new Region();
		HBox.setHgrow(headerSpacer, Priority.ALWAYS);
		HBox header = new HBox(8, title, headerSpacer, state);
		header.setAlignment(Pos.CENTER_LEFT);

		StackPane preview = new StackPane();
		preview.getStyleClass().add("mc-preview");
		preview.setPrefSize(300, 169);
		preview.setMinSize(300, 169);
		preview.setMaxSize(300, 169);
		Label previewText = new Label("Окно Minecraft\n(нативный тайлинг — этап 8)");
		previewText.getStyleClass().add("preview-text");
		previewText.setTextAlignment(TextAlignment.CENTER);
		preview.getChildren().add(previewText);

		VBox tile = new VBox(10, header, preview);
		tile.getStyleClass().add("tile");
		tile.setPrefWidth(324);
		tile.setMaxWidth(Region.USE_PREF_SIZE);
		return tile;
	}

	private Node buildStatusBar() {
		statusLabel.getStyleClass().add("status-text");
		ipcLabel.getStyleClass().add("status-meta");
		fpsLabel.getStyleClass().add("status-meta");

		Region spacer = new Region();
		HBox.setHgrow(spacer, Priority.ALWAYS);

		HBox statusBar = new HBox(16, statusLabel, spacer, ipcLabel, fpsLabel);
		statusBar.getStyleClass().add("status-bar");
		statusBar.setAlignment(Pos.CENTER_LEFT);
		return statusBar;
	}

	private void updateAccountsHeader() {
		long selected = accounts.stream().filter(AccountRow::selected).count();
		accountsHeader.setText("Аккаунты (" + selected + "/" + accounts.size() + ")");
	}

	private void setStatus(String message) {
		statusLabel.getStyleClass().remove("status-emergency");
		statusLabel.setText(message);
	}

	private void startAccounts(List<AccountRow> rows) {
		if (rows.isEmpty()) {
			setStatus("Нет выбранных аккаунтов");
			return;
		}

		int started = 0;
		String failure = null;
		for (AccountRow row : rows) {
			Path gameDir = resolveGameDir(row.id());
			if (gameDir == null) {
				return;
			}
			try {
				ipcService.startAccount(row.id(), gameDir);
				started++;
			} catch (Exception e) {
				failure = row.displayName() + ": " + e.getMessage();
			}
		}

		if (failure != null) {
			setStatus("IPC: запущено " + started + ", ошибка — " + failure);
		} else {
			setStatus("IPC подготовлен для " + started + " аккаунт(ов)");
		}
	}

	private Path resolveGameDir(String accountId) {
		String template = gameDirField.getText();
		if (template == null || template.isBlank()) {
			setStatus("Укажите каталог игры");
			return null;
		}

		String expanded = template.trim().replace("{account}", sanitize(accountId));
		try {
			return Path.of(expanded);
		} catch (InvalidPathException e) {
			setStatus("Некорректный путь: " + e.getMessage());
			return null;
		}
	}

	private void onIpcStatus(String accountId, String status) {
		Platform.runLater(() -> {
			Label state = tileStateLabels.get(accountId);
			if (state != null) {
				state.setText(status);
			}
			long active = accounts.stream()
					.filter(account -> ipcService.isAccountStarted(account.id()))
					.count();
			ipcLabel.setText("IPC: " + active + " сессий");
		});
	}

	private static String sanitize(String value) {
		if (value == null || value.isBlank()) {
			return "account";
		}
		return value.replaceAll("[^A-Za-z0-9._-]", "_");
	}

	private void triggerEmergencyStop() {
		statusLabel.setText("EMERGENCY STOP...");
		if (!statusLabel.getStyleClass().contains("status-emergency")) {
			statusLabel.getStyleClass().add("status-emergency");
		}

		Thread worker = new Thread(() -> {
			int sent = ipcService.sendStopToAll(true, "desktop emergency stop");
			ipcService.stopAll();
			Platform.runLater(() -> {
				statusLabel.setText("EMERGENCY STOP (stop отправлен: " + sent + ")");
				ipcLabel.setText("IPC: 0 сессий");
				if (!statusLabel.getStyleClass().contains("status-emergency")) {
					statusLabel.getStyleClass().add("status-emergency");
				}
			});
		}, "eurolux-emergency-stop");
		worker.setDaemon(true);
		worker.start();
	}

	private void showNotImplemented(String action) {
		setStatus(action + ": не реализовано");

		Alert alert = new Alert(Alert.AlertType.INFORMATION);
		alert.setTitle(APP_TITLE);
		alert.setHeaderText(action + " пока не реализовано");
		alert.setContentText("Эта функция появится на следующем этапе разработки.");
		if (stage != null) {
			alert.initOwner(stage);
		}
		alert.showAndWait();
	}

	private final class AccountCell extends ListCell<AccountRow> {
		private final CheckBox checkBox = new CheckBox();
		private final Label name = new Label();
		private final HBox row = new HBox(10, checkBox, name);

		private AccountCell() {
			row.setAlignment(Pos.CENTER_LEFT);
			row.getStyleClass().add("account-row");
			getStyleClass().add("account-cell");
			checkBox.setOnAction(event -> {
				int index = getIndex();
				if (index < 0 || index >= accounts.size()) {
					return;
				}
				AccountRow current = accounts.get(index);
				accounts.set(index, current.withSelected(checkBox.isSelected()));
				updateAccountsHeader();
			});
		}

		@Override
		protected void updateItem(AccountRow item, boolean empty) {
			super.updateItem(item, empty);
			if (empty || item == null) {
				setGraphic(null);
				return;
			}
			checkBox.setSelected(item.selected());
			name.setText(item.displayName());
			setGraphic(row);
		}
	}
}
