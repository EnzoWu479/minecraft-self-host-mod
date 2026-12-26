package dev.selfhost.drive;

import java.io.IOException;

public class DriveException extends IOException {
	private final int status;

	public DriveException(int status, String message) {
		super(message);
		this.status = status;
	}

	/** HTTP status returned by Google. */
	public int status() {
		return status;
	}
}
