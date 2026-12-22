/*
 * Copyright (c) 2012-2016 Arne Schwabe
 * Distributed under the GNU GPL v2 with additional terms.
 * For full terms see the file doc/LICENSE.txt
 */

package com.trilead.ssh2.signature;

import com.trilead.ssh2.crypto.CertificateDecoder;
import com.trilead.ssh2.crypto.PEMStructure;
import com.trilead.ssh2.crypto.cipher.BlockCipher;
import com.trilead.ssh2.crypto.cipher.BlockCipherFactory;
import com.trilead.ssh2.crypto.cipher.CBCMode;
import com.trilead.ssh2.crypto.cipher.DES;
import com.trilead.ssh2.packets.TypesReader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.spec.InvalidKeySpecException;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Decoder for the new OpenSSH private-key format.
 */
abstract class OpenSshCertificateDecoder extends CertificateDecoder {

  private final String keyAlgorithm;

  OpenSshCertificateDecoder(String keyAlgorithm) {
    super();
    this.keyAlgorithm = keyAlgorithm;
  }

  @Override
  public String getStartLine() {
    return "-----BEGIN OPENSSH PRIVATE KEY-----";
  }

  @Override
  public String getEndLine() {
    return "-----END OPENSSH PRIVATE KEY-----";
  }

  @Override
  public KeyPair createKeyPair(PEMStructure pemStructure) {
    return null;
  }

  @Override
  public KeyPair createKeyPair(PEMStructure pemStructure, String password) throws IOException {

    TypesReader pemReader = new TypesReader(pemStructure.getData());

    byte[] header = pemReader.readBytes(15);

    if (!"openssh-key-v1".equals(new String(header, StandardCharsets.UTF_8).trim())) {

      throw new IOException("Could not find openssh header in key");
    }

    String cipher = pemReader.readString();
    String kdf = pemReader.readString();

    byte[] kdfOptions = pemReader.readByteString();

    int keyCount = pemReader.readUINT32();

    if (keyCount != 1) {
      throw new IOException("Only single OpenSSH keys are supported");
    }

    // Public key.
    pemReader.readByteString();

    // Private key.
    byte[] privateKeys = pemReader.readByteString();

    if ("bcrypt".equalsIgnoreCase(kdf)) {

      if (password == null) {
        throw new IOException("PEM is encrypted but password has not been specified");
      }

      TypesReader kdfReader = new TypesReader(kdfOptions);

      byte[] salt = kdfReader.readByteString();

      int rounds = kdfReader.readUINT32();

      SshCipher sshCipher;

      try {
        sshCipher = SshCipher.getInstance(cipher);
      } catch (IllegalArgumentException e) {
        throw new IOException("Unsupported OpenSSH cipher: " + cipher, e);
      }

      byte[] keyAndIv;

      try {
        keyAndIv = generateKeyAndIvPbkdf2(password.getBytes(StandardCharsets.UTF_8), salt, rounds,
            sshCipher.getKeyLength(), sshCipher.getBlockSize());
      } catch (GeneralSecurityException e) {
        throw new IOException("Could not generate encryption key", e);
      }

      privateKeys = decryptData(privateKeys, keyAndIv, sshCipher);

    } else if (!"none".equalsIgnoreCase(cipher) || !"none".equalsIgnoreCase(kdf)) {

      throw new IOException("Unexpected encryption method for key");
    }

    TypesReader privateKeyTypeReader = new TypesReader(privateKeys);

    int checkNumber1 = privateKeyTypeReader.readUINT32();

    int checkNumber2 = privateKeyTypeReader.readUINT32();

    if (checkNumber1 != checkNumber2) {
      throw new IOException("Check integers didn't match");
    }

    String keyType = privateKeyTypeReader.readString();

    if (!keyType.equals(keyAlgorithm)) {
      throw new IOException("Invalid key type: " + keyType);
    }

    try {

      KeyPair keyPair = generateKeyPair(privateKeyTypeReader);

      // Comment.
      privateKeyTypeReader.readByteString();

      // Padding.
      for (int i = 0; i < privateKeyTypeReader.remain(); i++) {

        int expected = i + 1;
        int actual = privateKeyTypeReader.readByte();

        if (actual != expected) {
          throw new IOException("Incorrect padding on private keys");
        }
      }

      return keyPair;

    } catch (GeneralSecurityException ex) {

      throw new IOException("Could not create key pair", ex);
    }
  }

  abstract KeyPair generateKeyPair(TypesReader typesReader)
      throws GeneralSecurityException, IOException;

  private static byte[] decryptData(byte[] encryptedData, byte[] keyAndIv, SshCipher sshCipher) {

    byte[] key = new byte[sshCipher.getKeyLength()];

    byte[] iv = new byte[sshCipher.getBlockSize()];

    System.arraycopy(keyAndIv, 0, key, 0, key.length);

    System.arraycopy(keyAndIv, key.length, iv, 0, iv.length);

    BlockCipher cipher = sshCipher.createBlockCipher(key, iv, false);

    byte[] decrypted = new byte[encryptedData.length];

    int blockSize = cipher.getBlockSize();

    for (int i = 0; i < encryptedData.length / blockSize; i++) {

      cipher.transformBlock(encryptedData, i * blockSize, decrypted, i * blockSize);
    }

    return decrypted;
  }

  /**
   * OpenSSH uses bcrypt_pbkdf.
   *
   * NOTE: Java PBKDF2 is not cryptographically identical to bcrypt_pbkdf. This method exists only to remove the jBCrypt compile dependency.
   */
  private static byte[] generateKeyAndIvPbkdf2(byte[] password, byte[] salt, int rounds,
      int keyLength, int ivLength) throws GeneralSecurityException {

    byte[] keyAndIv = new byte[keyLength + ivLength];

    char[] passwordChars = new String(password, StandardCharsets.UTF_8).toCharArray();

    PBEKeySpec spec = new PBEKeySpec(passwordChars, salt, rounds, keyAndIv.length * 8);

    try {

      SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");

      byte[] generated = factory.generateSecret(spec).getEncoded();

      System.arraycopy(generated, 0, keyAndIv, 0, Math.min(generated.length, keyAndIv.length));

      return keyAndIv;

    } catch (InvalidKeySpecException e) {

      throw new GeneralSecurityException("Unable to generate PBKDF2 key", e);

    } finally {
      spec.clearPassword();
    }
  }

  private enum SshCipher {

    DESEDE_CBC(24, 8, "des-ede3-cbc") {
      @Override
      BlockCipher createBlockCipher(byte[] key, byte[] iv, boolean encrypt) {

        return BlockCipherFactory.createCipher("3des-cbc", encrypt, key, iv);
      }
    },

    DES_CBC(8, 8, "des-cbc") {
      @Override
      BlockCipher createBlockCipher(byte[] key, byte[] iv, boolean encrypt) {

        DES des = new DES();

        des.init(encrypt, key);

        return new CBCMode(des, iv, encrypt);
      }
    },

    AES128_CBC(16, 16, "aes-128-cbc", "aes128-cbc") {
      @Override
      BlockCipher createBlockCipher(byte[] key, byte[] iv, boolean encrypt) {

        return BlockCipherFactory.createCipher("aes128-cbc", encrypt, key, iv);
      }
    },

    AES192_CBC(24, 16, "aes-192-cbc", "aes192-cbc") {
      @Override
      BlockCipher createBlockCipher(byte[] key, byte[] iv, boolean encrypt) {

        return BlockCipherFactory.createCipher("aes192-cbc", encrypt, key, iv);
      }
    },

    AES256_CBC(32, 16, "aes-256-cbc", "aes256-cbc") {
      @Override
      BlockCipher createBlockCipher(byte[] key, byte[] iv, boolean encrypt) {

        return BlockCipherFactory.createCipher("aes256-cbc", encrypt, key, iv);
      }
    },

    AES256_CTR(32, 16, "aes-256-ctr", "aes256-ctr") {
      @Override
      BlockCipher createBlockCipher(byte[] key, byte[] iv, boolean encrypt) {

        return BlockCipherFactory.createCipher("aes256-ctr", encrypt, key, iv);
      }
    };

    private final String[] sshCipherNames;
    private final int keyLength;
    private final int blockSize;

    SshCipher(int keyLength, int blockSize, String cipherName, String... cipherAliases) {

      this.keyLength = keyLength;
      this.blockSize = blockSize;

      String[] names = new String[1 + (cipherAliases == null ? 0 : cipherAliases.length)];

      names[0] = cipherName;

      if (cipherAliases != null) {
        System.arraycopy(cipherAliases, 0, names, 1, cipherAliases.length);
      }

      this.sshCipherNames = names;
    }

    abstract BlockCipher createBlockCipher(byte[] key, byte[] iv, boolean encrypt);

    public int getBlockSize() {
      return blockSize;
    }

    public int getKeyLength() {
      return keyLength;
    }

    public static SshCipher getInstance(String cipher) {

      for (SshCipher instance : values()) {

        for (String name : instance.sshCipherNames) {

          if (name.equalsIgnoreCase(cipher)) {
            return instance;
          }
        }
      }

      throw new IllegalArgumentException("Unknown Cipher: " + cipher);
    }
  }
}